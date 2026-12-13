package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.model.ArchiveFormat
import com.example.model.CategoryStorageStat
import com.example.model.FileCategory
import com.example.model.FileHashes
import com.example.model.FileItem
import com.example.model.QuickStorageRoot
import com.example.model.SortField
import com.example.model.SortOrder
import com.example.model.StorageSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32

object FileSystemEngine {

    private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif", "svg")
    private val videoExts = setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "m4v", "3gp")
    private val audioExts = setOf("mp3", "wav", "flac", "ogg", "m4a", "aac", "opus")
    private val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "rtf", "epub")
    private val codeExts = setOf(
        "txt", "md", "rs", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h",
        "hpp", "go", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "sh", "gradle",
        "properties", "csv", "log", "html", "css", "sql", "env", "gitignore"
    )

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun getAppWorkspaceDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val workspace = File(base, "FerroxWorkspace")
        if (!workspace.exists()) workspace.mkdirs()
        return workspace
    }

    fun getInternalStorageDir(): File = Environment.getExternalStorageDirectory()

    fun getQuickStorageRoots(context: Context): List<QuickStorageRoot> {
        val roots = mutableListOf<QuickStorageRoot>()
        val workspace = getAppWorkspaceDir(context)
        roots += QuickStorageRoot(
            id = "workspace",
            label = "Workspace",
            path = workspace.absolutePath,
            subtitle = "Ready now · Read/Write"
        )
        val internal = getInternalStorageDir()
        roots += QuickStorageRoot(
            id = "internal",
            label = "Internal",
            path = internal.absolutePath,
            subtitle = if (hasAllFilesAccess()) "Full device storage" else "Requires access"
        )
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (downloads != null) {
            roots += QuickStorageRoot(
                id = "downloads",
                label = "Downloads",
                path = downloads.absolutePath,
                subtitle = "Public downloads"
            )
        }
        val documents = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        if (documents != null) {
            roots += QuickStorageRoot(
                id = "documents",
                label = "Documents",
                path = documents.absolutePath,
                subtitle = "Saved documents"
            )
        }
        val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        if (pictures != null) {
            roots += QuickStorageRoot(
                id = "pictures",
                label = "Pictures",
                path = pictures.absolutePath,
                subtitle = "Photos & screenshots"
            )
        }
        return roots
    }

    fun classifyFile(file: File): FileCategory {
        if (file.isDirectory) return FileCategory.FOLDER
        val nameLower = file.name.lowercase()
        if (nameLower.endsWith(".apk")) return FileCategory.APK
        if (ArchiveFormat.detect(file.name) != null) return FileCategory.ARCHIVE
        val ext = file.extension.lowercase()
        return when {
            ext in imageExts -> FileCategory.IMAGE
            ext in videoExts -> FileCategory.VIDEO
            ext in audioExts -> FileCategory.AUDIO
            ext in docExts -> FileCategory.DOCUMENT
            ext in codeExts -> FileCategory.CODE
            else -> FileCategory.OTHER
        }
    }

    fun isTextPreviewable(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in codeExts || ext.isEmpty()
    }

    fun isImagePreviewable(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in imageExts && ext != "svg"
    }

    fun isPdfPreviewable(fileName: String): Boolean {
        return fileName.substringAfterLast('.', "").equals("pdf", ignoreCase = true)
    }

    fun isAudioPreviewable(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in audioExts
    }

    fun isVideoPreviewable(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in videoExts
    }

    suspend fun computeDirectorySize(dir: File): Long = withContext(Dispatchers.IO) {
        if (!dir.exists()) return@withContext 0L
        if (dir.isFile) return@withContext dir.length()
        RustEngineBridge.fastDirSizeOrNull(dir.absolutePath)?.let { return@withContext it }
        var total = 0L
        val queue = ArrayDeque<File>()
        queue.add(dir)
        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val cur = queue.removeFirst()
            cur.listFiles()?.forEach { child ->
                if (child.isDirectory) queue.addLast(child) else total += child.length()
            }
        }
        total
    }

    fun toFileItem(
        file: File,
        countChildren: Boolean = false,
        includePermissions: Boolean = false
    ): FileItem {
        val name = file.name.ifEmpty { file.absolutePath }
        val isDir = file.isDirectory
        val ext = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { name.contains('.') }.orEmpty()
        val archiveFmt = if (!isDir) ArchiveFormat.detect(name) else null
        val sizeBytes = if (isDir) 0L else file.length()
        val lastModified = file.lastModified()
        val childCount = if (isDir && countChildren) {
            runCatching { file.list()?.size ?: 0 }.getOrDefault(0)
        } else -1
        val perms = if (includePermissions) {
            buildString(4) {
                append(if (isDir) 'd' else '-')
                append(if (file.canRead()) 'r' else '-')
                append(if (file.canWrite()) 'w' else '-')
                append(if (file.canExecute()) 'x' else '-')
            }
        } else ""

        val category = when {
            isDir -> FileCategory.FOLDER
            ext == "apk" -> FileCategory.APK
            archiveFmt != null -> FileCategory.ARCHIVE
            ext in imageExts -> FileCategory.IMAGE
            ext in videoExts -> FileCategory.VIDEO
            ext in audioExts -> FileCategory.AUDIO
            ext in docExts -> FileCategory.DOCUMENT
            ext in codeExts -> FileCategory.CODE
            else -> FileCategory.OTHER
        }

        val sizeLabel = if (isDir) {
            if (childCount >= 0) "$childCount item${if (childCount == 1) "" else "s"}" else "Folder"
        } else {
            formatBytes(sizeBytes)
        }
        val dateLabel = formatTimestamp(lastModified)
        val fullMeta = "$sizeLabel · $dateLabel"

        val canThumb = !isDir && (
            (category == FileCategory.IMAGE && ext != "svg") ||
                category == FileCategory.VIDEO ||
                category == FileCategory.AUDIO ||
                category == FileCategory.APK ||
                ext == "pdf"
            )

        return FileItem(
            path = file.absolutePath,
            name = name,
            isDirectory = isDir,
            sizeBytes = sizeBytes,
            lastModified = lastModified,
            extension = ext,
            category = category,
            childCount = childCount,
            permissions = perms,
            isHidden = name.startsWith("."),
            archiveFormat = archiveFmt,
            formattedSize = sizeLabel,
            formattedMeta = fullMeta,
            formattedCompactMeta = sizeLabel,
            supportsThumbnail = canThumb
        )
    }

    suspend fun listDirectory(
        dir: File,
        showHidden: Boolean,
        sortField: SortField,
        sortOrder: SortOrder,
        foldersFirst: Boolean
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val raw = dir.listFiles() ?: return@withContext emptyList()
        val items = raw
            .filter { showHidden || !it.name.startsWith(".") }
            .map { toFileItem(it) }
        sortItems(items, sortField, sortOrder, foldersFirst)
    }

    fun sortItems(
        items: List<FileItem>,
        sortField: SortField,
        sortOrder: SortOrder,
        foldersFirst: Boolean
    ): List<FileItem> {
        val baseComparator: Comparator<FileItem> = when (sortField) {
            SortField.NAME -> compareBy { it.name.lowercase() }
            SortField.DATE -> compareBy { it.lastModified }
            SortField.SIZE -> compareBy { it.sizeBytes }
            SortField.TYPE -> compareBy<FileItem> { it.extension }.thenBy { it.name.lowercase() }
        }
        val ordered = if (sortOrder == SortOrder.DESC) baseComparator.reversed() else baseComparator
        return if (foldersFirst) {
            items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(ordered))
        } else {
            items.sortedWith(ordered)
        }
    }

    suspend fun searchRecursive(
        rootDir: File,
        query: String,
        categoryFilter: FileCategory? = null,
        showHidden: Boolean = false,
        maxResults: Int = 300
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        // Fast native Rayon parallel search when libferrox_core.so is loaded
        if (q.isNotEmpty()) {
            val nativePaths = RustEngineBridge.fastSearchOrNull(
                rootPath = rootDir.absolutePath,
                query = q,
                includeHidden = showHidden,
                limit = if (categoryFilter == null) maxResults else maxResults * 3
            )
            if (nativePaths != null) {
                return@withContext nativePaths.asSequence()
                    .map { File(it) }
                    .filter { it.exists() }
                    .map { toFileItem(it) }
                    .filter { categoryFilter == null || it.category == categoryFilter }
                    .take(maxResults)
                    .toList()
            }
        }

        val matches = mutableListOf<FileItem>()
        val queue = ArrayDeque<File>()
        queue.add(rootDir)

        while (queue.isNotEmpty() && matches.size < maxResults) {
            currentCoroutineContext().ensureActive()
            val dir = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (!showHidden && child.name.startsWith(".")) continue
                val item = toFileItem(child)
                val nameMatches = q.isEmpty() || item.name.lowercase().contains(q)
                val catMatches = categoryFilter == null || item.category == categoryFilter
                if (nameMatches && catMatches) {
                    matches += item
                    if (matches.size >= maxResults) break
                }
                if (child.isDirectory && child.canRead()) {
                    queue.addLast(child)
                }
            }
        }
        matches
    }

    suspend fun discoverArchives(roots: List<File>, maxResults: Int = 250): List<FileItem> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, FileItem>()
            for (root in roots) {
                if (!root.exists() || !root.canRead()) continue
                val queue = ArrayDeque<Pair<File, Int>>()
                queue.add(root to 0)
                while (queue.isNotEmpty() && found.size < maxResults) {
                    currentCoroutineContext().ensureActive()
                    val (dir, depth) = queue.removeFirst()
                    if (depth > 6) continue
                    val children = dir.listFiles() ?: continue
                    for (child in children) {
                        if (child.name.startsWith(".")) continue
                        if (child.isDirectory) {
                            if (child.name != "Android" || depth == 0) {
                                queue.addLast(child to (depth + 1))
                            }
                        } else if (ArchiveFormat.detect(child.name) != null) {
                            found[child.absolutePath] = toFileItem(child)
                            if (found.size >= maxResults) break
                        }
                    }
                }
            }
            found.values.sortedByDescending { it.lastModified }
        }

    suspend fun createFolder(parent: File, name: String): File = withContext(Dispatchers.IO) {
        val clean = sanitizeFileName(name)
        val target = File(parent, clean)
        if (target.exists()) throw IOException("A file or folder named '$clean' already exists.")
        if (!target.mkdirs()) throw IOException("Unable to create folder '$clean'.")
        target
    }

    suspend fun createTextFile(parent: File, name: String, initialContent: String = ""): File =
        withContext(Dispatchers.IO) {
            val clean = sanitizeFileName(name)
            val target = File(parent, clean)
            if (target.exists()) throw IOException("A file named '$clean' already exists.")
            target.writeText(initialContent)
            target
        }

    suspend fun renameItem(source: File, newName: String): File = withContext(Dispatchers.IO) {
        val clean = sanitizeFileName(newName)
        val parent = source.parentFile ?: throw IOException("Cannot rename root directory.")
        val target = File(parent, clean)
        if (target.exists()) throw IOException("'$clean' already exists in this folder.")
        if (!source.renameTo(target)) throw IOException("Failed to rename '${source.name}'.")
        target
    }

    suspend fun batchRename(
        sources: List<File>,
        prefix: String,
        startIndex: Int = 1
    ): Int = withContext(Dispatchers.IO) {
        val cleanPrefix = sanitizeFileName(prefix)
        val digits = (startIndex + sources.size).toString().length.coerceAtLeast(2)
        var renamed = 0
        sources.sortedBy { it.name.lowercase() }.forEachIndexed { idx, file ->
            currentCoroutineContext().ensureActive()
            val parent = file.parentFile ?: return@forEachIndexed
            val num = (startIndex + idx).toString().padStart(digits, '0')
            val ext = if (file.isFile && file.extension.isNotEmpty()) ".${file.extension}" else ""
            val target = resolveUniqueFile(parent, "${cleanPrefix}_${num}$ext")
            if (file.renameTo(target)) renamed++
        }
        renamed
    }

    suspend fun deleteItems(
        files: List<File>,
        onProgress: (name: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val total = files.size.coerceAtLeast(1)
        files.forEachIndexed { idx, file ->
            currentCoroutineContext().ensureActive()
            onProgress(file.name, idx + 1, total)
            if (file.exists() && !file.deleteRecursively()) {
                throw IOException("Could not delete '${file.name}'.")
            }
        }
    }

    suspend fun copyOrMoveItems(
        sources: List<File>,
        destDir: File,
        isMove: Boolean,
        onProgress: (name: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ) = withContext(Dispatchers.IO) {
        if (!destDir.exists()) destDir.mkdirs()
        val total = sources.size.coerceAtLeast(1)
        sources.forEachIndexed { idx, src ->
            currentCoroutineContext().ensureActive()
            onProgress(src.name, idx + 1, total)
            if (!src.exists()) return@forEachIndexed
            if (src.isDirectory && destDir.canonicalPath.startsWith(src.canonicalPath + File.separator)) {
                throw IOException("Cannot ${if (isMove) "move" else "copy"} '${src.name}' into itself.")
            }
            val dest = resolveUniqueFile(destDir, src.name)
            if (isMove && src.renameTo(dest)) {
                return@forEachIndexed
            }
            copyRecursive(src, dest)
            if (isMove) {
                src.deleteRecursively()
            }
        }
    }

    private suspend fun copyRecursive(src: File, dst: File) {
        currentCoroutineContext().ensureActive()
        if (src.isDirectory) {
            if (!dst.exists()) dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursive(child, File(dst, child.name))
            }
        } else {
            dst.parentFile?.mkdirs()
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                    }
                }
            }
            dst.setLastModified(src.lastModified())
        }
    }

    fun resolveUniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    suspend fun computeHashes(file: File): FileHashes = withContext(Dispatchers.IO) {
        if (!file.exists() || file.isDirectory) {
            throw IOException("Hashes can only be computed for regular files.")
        }
        val crc = CRC32()
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        var total = 0L

        BufferedInputStream(FileInputStream(file), 64 * 1024).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                crc.update(buf, 0, read)
                md5.update(buf, 0, read)
                sha1.update(buf, 0, read)
                sha256.update(buf, 0, read)
                total += read
            }
        }

        val rustSha = RustEngineBridge.computeSha256OrNull(file.absolutePath)
        FileHashes(
            crc32 = crc.value.toString(16).uppercase().padStart(8, '0'),
            md5 = md5.digest().toHexString(),
            sha1 = sha1.digest().toHexString(),
            sha256 = rustSha ?: sha256.digest().toHexString(),
            bytesProcessed = total,
            computedByRustJni = rustSha != null
        )
    }

    suspend fun readTextPreview(file: File, maxBytes: Int = 512 * 1024): Pair<String, Boolean> =
        withContext(Dispatchers.IO) {
            val truncated = file.length() > maxBytes
            val bytes = FileInputStream(file).use { input ->
                val targetLen = minOf(file.length(), maxBytes.toLong()).toInt().coerceAtLeast(0)
                val buf = ByteArray(targetLen)
                var offset = 0
                while (offset < targetLen) {
                    val read = input.read(buf, offset, targetLen - offset)
                    if (read <= 0) break
                    offset += read
                }
                if (offset == targetLen) buf else buf.copyOf(offset)
            }
            String(bytes, Charsets.UTF_8) to truncated
        }

    suspend fun saveTextFile(file: File, content: String) = withContext(Dispatchers.IO) {
        file.writeText(content, Charsets.UTF_8)
    }

    suspend fun readHexPreview(file: File, maxBytes: Int = 16 * 1024): List<String> =
        withContext(Dispatchers.IO) {
            val bytes = FileInputStream(file).use { input ->
                val len = minOf(file.length(), maxBytes.toLong()).toInt().coerceAtLeast(0)
                val buf = ByteArray(len)
                var off = 0
                while (off < len) {
                    val read = input.read(buf, off, len - off)
                    if (read <= 0) break
                    off += read
                }
                if (off == len) buf else buf.copyOf(off)
            }
            formatHexLines(bytes)
        }

    fun formatHexLines(bytes: ByteArray): List<String> {
        val lines = ArrayList<String>((bytes.size + 15) / 16)
        var offset = 0
        while (offset < bytes.size) {
            val lineLen = minOf(16, bytes.size - offset)
            val sb = StringBuilder(76)
            sb.append(offset.toString(16).uppercase().padStart(6, '0')).append("  ")
            for (i in 0 until 16) {
                if (i < lineLen) {
                    sb.append((bytes[offset + i].toInt() and 0xFF).toString(16).uppercase().padStart(2, '0'))
                } else {
                    sb.append("  ")
                }
                sb.append(if (i == 7) "  " else " ")
            }
            sb.append(" ")
            for (i in 0 until lineLen) {
                val c = bytes[offset + i].toInt() and 0xFF
                sb.append(if (c in 32..126) c.toChar() else '.')
            }
            lines += sb.toString()
            offset += 16
        }
        return lines
    }

    suspend fun importDocumentUri(context: Context, uri: Uri, destDir: File): File =
        withContext(Dispatchers.IO) {
            if (!destDir.exists()) destDir.mkdirs()
            val displayName = queryUriDisplayName(context, uri) ?: "imported_file_${System.currentTimeMillis()}"
            val target = resolveUniqueFile(destDir, sanitizeFileName(displayName))
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IOException("Unable to read selected file.")
            target
        }

    suspend fun copyContentUriToCache(context: Context, uri: Uri): File =
        withContext(Dispatchers.IO) {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                val direct = File(uri.path!!)
                if (direct.exists() && direct.canRead()) return@withContext direct
            }
            val cacheFolder = File(context.cacheDir, "external_archives").apply { mkdirs() }
            val displayName = queryUriDisplayName(context, uri) ?: "archive_${System.currentTimeMillis()}.zip"
            val safeName = sanitizeFileName(displayName)
            val target = File(cacheFolder, safeName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IOException("Cannot read external archive URI.")
            target
        }

    private fun queryUriDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    suspend fun analyzeStorage(rootDir: File, rootLabel: String): StorageSummary =
        withContext(Dispatchers.IO) {
            val statFs = runCatching { StatFs(rootDir.absolutePath) }.getOrNull()
            val totalBytes = statFs?.totalBytes ?: 0L
            val freeBytes = statFs?.availableBytes ?: 0L
            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)

            val categoryBytes = LinkedHashMap<FileCategory, Long>()
            val categoryCounts = LinkedHashMap<FileCategory, Int>()
            val topLarge = mutableListOf<FileItem>()

            val queue = ArrayDeque<Pair<File, Int>>()
            queue.add(rootDir to 0)
            var scannedFiles = 0

            while (queue.isNotEmpty() && scannedFiles < 8000) {
                currentCoroutineContext().ensureActive()
                val (dir, depth) = queue.removeFirst()
                if (depth > 8) continue
                val children = dir.listFiles() ?: continue
                for (child in children) {
                    if (child.isDirectory) {
                        if (child.canRead() && !child.name.startsWith(".")) {
                            queue.addLast(child to (depth + 1))
                        }
                    } else {
                        scannedFiles++
                        val item = toFileItem(child)
                        categoryBytes[item.category] = (categoryBytes[item.category] ?: 0L) + item.sizeBytes
                        categoryCounts[item.category] = (categoryCounts[item.category] ?: 0) + 1
                        if (item.sizeBytes > 0L) {
                            topLarge += item
                        }
                    }
                }
            }

            val stats = categoryBytes.entries
                .map { (cat, bytes) ->
                    CategoryStorageStat(
                        category = cat,
                        bytes = bytes,
                        fileCount = categoryCounts[cat] ?: 0
                    )
                }
                .sortedByDescending { it.bytes }

            val largeFiles = topLarge
                .sortedByDescending { it.sizeBytes }
                .take(15)

            StorageSummary(
                totalBytes = totalBytes,
                freeBytes = freeBytes,
                usedBytes = usedBytes,
                categories = stats,
                largeFiles = largeFiles,
                scannedRootLabel = rootLabel
            )
        }

    fun buildOpenIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = guessMimeType(file.name)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareIntent(context: Context, files: List<File>): Intent {
        val uris = ArrayList(
            files.filter { it.isFile }.map {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
            }
        )
        return if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = guessMimeType(files.first().name)
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim().replace('/', '_').replace('\\', '_').replace('\u0000', '_')
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") {
            throw IOException("Invalid file or folder name.")
        }
        return cleaned
    }

    private val timestampFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.getDefault())
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIdx = -1
        while (value >= 1024.0 && unitIdx < units.lastIndex) {
            value /= 1024.0
            unitIdx++
        }
        return if (value >= 100.0) {
            "${value.toLong()} ${units[unitIdx]}"
        } else {
            val tenths = ((value * 10.0) + 0.5).toLong()
            val whole = tenths / 10L
            val frac = tenths % 10L
            if (frac == 0L) "$whole ${units[unitIdx]}" else "$whole.$frac ${units[unitIdx]}"
        }
    }

    fun formatTimestamp(millis: Long): String {
        if (millis <= 0L) return "—"
        return timestampFormatter.get()?.format(Date(millis)) ?: "—"
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}
