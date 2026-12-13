package com.example.engine

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.model.ApkInspectionInfo
import com.example.model.CleanerScanResult
import com.example.model.DuplicateGroup
import com.example.model.FileItem
import com.example.model.TrashItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID

/**
 * Recycle Bin / Trash Manager with safe metadata tracking and 1-tap restore.
 */
object TrashManager {

    private fun getTrashDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, ".FerroxTrash").apply { if (!exists()) mkdirs() }
    }

    private fun getMetaDir(context: Context): File {
        return File(getTrashDir(context), "_meta").apply { if (!exists()) mkdirs() }
    }

    suspend fun moveToTrash(
        context: Context,
        files: List<File>,
        onProgress: (name: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        val trashDir = getTrashDir(context)
        val metaDir = getMetaDir(context)
        val total = files.size.coerceAtLeast(1)
        var moved = 0

        files.forEachIndexed { idx, src ->
            currentCoroutineContext().ensureActive()
            onProgress(src.name, idx + 1, total)
            if (!src.exists()) return@forEachIndexed
            // Avoid trashing items already inside the trash bin
            if (src.canonicalPath.startsWith(trashDir.canonicalPath)) {
                src.deleteRecursively()
                moved++
                return@forEachIndexed
            }

            val id = UUID.randomUUID().toString()
            val payloadTarget = File(trashDir, "${id}_${src.name}")
            val sizeBytes = if (src.isDirectory) FileSystemEngine.computeDirectorySize(src) else src.length()
            val isDir = src.isDirectory

            val renamed = src.renameTo(payloadTarget)
            if (!renamed) {
                FileSystemEngine.copyOrMoveItems(listOf(src), trashDir, isMove = true)
                val copied = File(trashDir, src.name)
                if (copied.exists() && copied != payloadTarget) {
                    copied.renameTo(payloadTarget)
                }
            }

            if (payloadTarget.exists()) {
                val props = Properties().apply {
                    setProperty("id", id)
                    setProperty("originalPath", src.absolutePath)
                    setProperty("originalName", src.name)
                    setProperty("trashedFilePath", payloadTarget.absolutePath)
                    setProperty("sizeBytes", sizeBytes.toString())
                    setProperty("deletedAtMillis", System.currentTimeMillis().toString())
                    setProperty("isDirectory", isDir.toString())
                }
                File(metaDir, "$id.meta").outputStream().use { out ->
                    props.store(out, "Ferrox Trash Entry")
                }
                moved++
            }
        }
        moved
    }

    suspend fun listTrash(context: Context): List<TrashItem> = withContext(Dispatchers.IO) {
        val metaDir = getMetaDir(context)
        val metaFiles = metaDir.listFiles { f -> f.isFile && f.name.endsWith(".meta") } ?: return@withContext emptyList()
        metaFiles.mapNotNull { metaFile ->
            runCatching {
                val props = Properties().apply {
                    metaFile.inputStream().use { load(it) }
                }
                val payloadPath = props.getProperty("trashedFilePath") ?: return@mapNotNull null
                val payload = File(payloadPath)
                if (!payload.exists()) {
                    metaFile.delete()
                    return@mapNotNull null
                }
                TrashItem(
                    id = props.getProperty("id") ?: metaFile.nameWithoutExtension,
                    originalPath = props.getProperty("originalPath") ?: "",
                    originalName = props.getProperty("originalName") ?: payload.name,
                    trashedFilePath = payloadPath,
                    sizeBytes = props.getProperty("sizeBytes")?.toLongOrNull() ?: payload.length(),
                    deletedAtMillis = props.getProperty("deletedAtMillis")?.toLongOrNull() ?: payload.lastModified(),
                    isDirectory = props.getProperty("isDirectory")?.toBooleanStrictOrNull() ?: payload.isDirectory
                )
            }.getOrNull()
        }.sortedByDescending { it.deletedAtMillis }
    }

    suspend fun restoreItem(context: Context, item: TrashItem): File = withContext(Dispatchers.IO) {
        val payload = File(item.trashedFilePath)
        if (!payload.exists()) throw IOException("Trashed item no longer exists.")

        val desiredOrig = File(item.originalPath)
        val targetParent = desiredOrig.parentFile?.takeIf { it.exists() || it.mkdirs() }
            ?: FileSystemEngine.getAppWorkspaceDir(context)
        val restoredTarget = FileSystemEngine.resolveUniqueFile(targetParent, item.originalName)

        if (!payload.renameTo(restoredTarget)) {
            FileSystemEngine.copyOrMoveItems(listOf(payload), targetParent, isMove = true)
            val moved = File(targetParent, payload.name)
            if (moved.exists() && moved != restoredTarget) {
                moved.renameTo(restoredTarget)
            }
        }
        File(getMetaDir(context), "${item.id}.meta").delete()
        restoredTarget
    }

    suspend fun deletePermanently(context: Context, item: TrashItem) = withContext(Dispatchers.IO) {
        File(item.trashedFilePath).deleteRecursively()
        File(getMetaDir(context), "${item.id}.meta").delete()
    }

    suspend fun emptyTrash(context: Context): Int = withContext(Dispatchers.IO) {
        val items = listTrash(context)
        items.forEach { item ->
            File(item.trashedFilePath).deleteRecursively()
            File(getMetaDir(context), "${item.id}.meta").delete()
        }
        items.size
    }
}

/**
 * Duplicate File Finder (size pre-filter + SHA-256 verification) & Empty Folder Cleaner.
 */
object CleanerEngine {

    suspend fun scanForDuplicatesAndEmptyFolders(
        rootDir: File,
        rootLabel: String,
        maxFiles: Int = 6000
    ): CleanerScanResult = withContext(Dispatchers.IO) {
        val filesBySize = HashMap<Long, MutableList<File>>()
        val emptyFolders = mutableListOf<FileItem>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(rootDir to 0)
        var scannedFiles = 0

        while (queue.isNotEmpty() && scannedFiles < maxFiles) {
            currentCoroutineContext().ensureActive()
            val (dir, depth) = queue.removeFirst()
            if (depth > 8) continue
            val children = dir.listFiles() ?: continue
            if (children.isEmpty() && depth > 0 && !dir.name.startsWith(".")) {
                emptyFolders += FileSystemEngine.toFileItem(dir, countChildren = true)
                continue
            }
            for (child in children) {
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    if (child.canRead()) {
                        queue.addLast(child to (depth + 1))
                    }
                } else {
                    scannedFiles++
                    val len = child.length()
                    if (len > 0L) {
                        filesBySize.getOrPut(len) { mutableListOf() }.add(child)
                    }
                }
            }
        }

        val duplicateGroups = mutableListOf<DuplicateGroup>()
        for ((size, candidates) in filesBySize) {
            if (candidates.size < 2) continue
            val byHash = LinkedHashMap<String, MutableList<FileItem>>()
            for (file in candidates) {
                currentCoroutineContext().ensureActive()
                val sha = computeFastSha256(file) ?: continue
                byHash.getOrPut(sha) { mutableListOf() }.add(FileSystemEngine.toFileItem(file))
            }
            for ((sha, group) in byHash) {
                if (group.size >= 2) {
                    duplicateGroups += DuplicateGroup(
                        sha256 = sha,
                        sizeBytes = size,
                        files = group.sortedBy { it.lastModified }
                    )
                }
            }
        }

        CleanerScanResult(
            duplicateGroups = duplicateGroups.sortedByDescending { it.reclaimableBytes },
            emptyFolders = emptyFolders.sortedBy { it.path.lowercase() },
            scannedRootLabel = rootLabel
        )
    }

    private suspend fun computeFastSha256(file: File): String? {
        RustEngineBridge.computeSha256OrNull(file.absolutePath)?.let { return it }
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            BufferedInputStream(FileInputStream(file), 64 * 1024).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}

/**
 * Policy-compliant APK file inspector using PackageManager.getPackageArchiveInfo.
 * Requires ZERO restricted permissions (no QUERY_ALL_PACKAGES or REQUEST_INSTALL_PACKAGES).
 */
object ApkInspector {

    @Suppress("DEPRECATION")
    suspend fun inspectApk(context: Context, apkFile: File): ApkInspectionInfo = withContext(Dispatchers.IO) {
        if (!apkFile.exists() || !apkFile.isFile) {
            throw IOException("APK file does not exist.")
        }
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }

        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        } ?: throw IOException("Unable to parse Android package manifest in '${apkFile.name}'.")

        val appInfo = info.applicationInfo
        if (appInfo != null) {
            appInfo.sourceDir = apkFile.absolutePath
            appInfo.publicSourceDir = apkFile.absolutePath
        }
        val label = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: apkFile.nameWithoutExtension

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            appInfo?.minSdkVersion ?: 0
        } else {
            0
        }
        val targetSdk = appInfo?.targetSdkVersion ?: 0
        val permissions = info.requestedPermissions?.toList()?.sorted() ?: emptyList()

        val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                ?: info.signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
        } else {
            info.signatures?.firstOrNull()?.toByteArray()
        }
        val signingSha256 = if (sigBytes != null) {
            MessageDigest.getInstance("SHA-256")
                .digest(sigBytes)
                .joinToString(":") { "%02X".format(it) }
        } else {
            "Not available (v2/v3 signature or unsigned)"
        }

        ApkInspectionInfo(
            fileName = apkFile.name,
            filePath = apkFile.absolutePath,
            fileSize = apkFile.length(),
            appLabel = label,
            packageName = info.packageName ?: "unknown",
            versionName = info.versionName ?: "—",
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            permissions = permissions,
            signingSha256 = signingSha256
        )
    }
}
