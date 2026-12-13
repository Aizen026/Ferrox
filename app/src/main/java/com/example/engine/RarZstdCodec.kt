package com.example.engine

import com.example.model.ArchiveEntryItem
import com.example.model.ArchiveFormat
import com.example.model.ArchiveTestResult
import com.example.model.CompressionLevel
import com.github.junrar.Archive
import com.github.junrar.exception.RarException
import com.github.junrar.exception.UnsupportedRarV5Exception
import com.github.luben.zstd.ZstdInputStream
import com.github.luben.zstd.ZstdOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * RAR (.rar via junrar) and Zstandard (.zst, .tar.zst via zstd-jni + Rust JNI fast-path) codecs
 * with strict Zip-Slip protection on every extraction.
 */
object RarZstdCodec {

    // -------------------------------------------------------------------------
    // RAR (.rar)
    // -------------------------------------------------------------------------

    fun listRarEntries(archiveFile: File, password: String? = null): List<ArchiveEntryItem> {
        return openRar(archiveFile, password).use { rar ->
            rar.fileHeaders.mapNotNull { header ->
                val rawName = header.fileName ?: return@mapNotNull null
                val clean = rawName.replace('\\', '/').trimStart('/').trimEnd('/')
                if (clean.isEmpty()) return@mapNotNull null
                val parent = clean.substringBeforeLast('/', "")
                val name = clean.substringAfterLast('/')
                ArchiveEntryItem(
                    entryPath = clean,
                    name = name,
                    parentPath = parent,
                    isDirectory = header.isDirectory,
                    uncompressedSize = header.fullUnpackSize.coerceAtLeast(0L),
                    compressedSize = header.fullPackSize.coerceAtLeast(0L),
                    crc32 = header.fileCRC.toLong() and 0xFFFFFFFFL,
                    isEncrypted = header.isEncrypted,
                    lastModified = header.mTime?.time ?: archiveFile.lastModified()
                )
            }
        }
    }

    suspend fun extractRar(
        archiveFile: File,
        destDir: File,
        password: String? = null,
        selectedEntryPaths: Set<String>? = null,
        onProgress: (currentItem: String, processed: Int, total: Int) -> Unit
    ): Int {
        if (!destDir.exists()) destDir.mkdirs()
        return openRar(archiveFile, password).use { rar ->
            val headers = rar.fileHeaders.filter { header ->
                val clean = (header.fileName ?: "").replace('\\', '/').trimStart('/').trimEnd('/')
                if (clean.isEmpty()) return@filter false
                selectedEntryPaths == null || selectedEntryPaths.any { sel ->
                    clean == sel || clean.startsWith("$sel/")
                }
            }
            if (headers.any { it.isEncrypted } && password.isNullOrEmpty()) {
                throw ArchivePasswordRequiredException("This RAR archive is password-protected.")
            }
            val total = headers.size.coerceAtLeast(1)
            var extracted = 0
            headers.forEachIndexed { idx, header ->
                currentCoroutineContext().ensureActive()
                val clean = (header.fileName ?: "").replace('\\', '/').trimStart('/').trimEnd('/')
                onProgress(clean, idx + 1, total)
                val target = safeResolve(destDir, clean)
                if (header.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { out ->
                        rar.extractFile(header, out)
                    }
                    header.mTime?.time?.let { target.setLastModified(it) }
                }
                extracted++
            }
            extracted
        }
    }

    fun readRarEntryBytes(
        archiveFile: File,
        entryPath: String,
        password: String? = null,
        maxBytes: Int = 512 * 1024
    ): ByteArray {
        val targetClean = entryPath.trimStart('/').trimEnd('/')
        return openRar(archiveFile, password).use { rar ->
            val header = rar.fileHeaders.firstOrNull {
                (it.fileName ?: "").replace('\\', '/').trimStart('/').trimEnd('/') == targetClean
            } ?: throw IOException("RAR entry not found: $entryPath")
            if (header.isEncrypted && password.isNullOrEmpty()) {
                throw ArchivePasswordRequiredException("This RAR entry requires a password.")
            }
            val out = BoundedByteArrayOutputStream(maxBytes)
            runCatching { rar.extractFile(header, out) }.onFailure { err ->
                if (out.size() == 0) throw err
            }
            out.toByteArray()
        }
    }

    suspend fun testRar(archiveFile: File, password: String? = null): ArchiveTestResult {
        return try {
            openRar(archiveFile, password).use { rar ->
                val headers = rar.fileHeaders
                if (headers.any { it.isEncrypted } && password.isNullOrEmpty()) {
                    throw ArchivePasswordRequiredException("This RAR archive requires a password.")
                }
                var totalBytes = 0L
                val sink = CountingNullOutputStream()
                headers.forEach { header ->
                    currentCoroutineContext().ensureActive()
                    if (!header.isDirectory) {
                        val before = sink.count
                        rar.extractFile(header, sink)
                        totalBytes += (sink.count - before)
                    }
                }
                ArchiveTestResult(
                    archiveName = archiveFile.name,
                    format = ArchiveFormat.RAR,
                    passed = true,
                    entriesVerified = headers.size,
                    totalUncompressedBytes = totalBytes,
                    isEncrypted = headers.any { it.isEncrypted },
                    message = "Verified ${headers.size} RAR entries cleanly."
                )
            }
        } catch (e: ArchivePasswordRequiredException) {
            throw e
        } catch (e: UnsupportedRarV5Exception) {
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.RAR,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "RAR5 archives are not supported by the pure-JVM decoder. Convert or re-pack as 7Z, ZIP, or TAR.ZST."
            )
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.RAR,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "RAR integrity check failed: ${e.message ?: "Corrupt archive"}"
            )
        }
    }

    private fun openRar(archiveFile: File, password: String?): Archive {
        return try {
            if (!password.isNullOrEmpty()) {
                Archive(archiveFile, password)
            } else {
                Archive(archiveFile)
            }
        } catch (e: UnsupportedRarV5Exception) {
            throw IOException("RAR5 format is not yet supported for direct unpacking. Try RAR4, 7Z, ZIP, or TAR.ZST.", e)
        } catch (e: RarException) {
            val msg = e.message.orEmpty()
            if (msg.contains("password", ignoreCase = true) || msg.contains("encrypt", ignoreCase = true)) {
                throw ArchivePasswordRequiredException("Incorrect or missing RAR password.")
            }
            throw IOException("Failed to open RAR archive: ${e.message ?: "Corrupt header"}", e)
        }
    }

    // -------------------------------------------------------------------------
    // Zstandard Single Stream (.zst)
    // -------------------------------------------------------------------------

    fun zstdLevelFor(level: CompressionLevel): Int = when (level) {
        CompressionLevel.STORE -> 1
        CompressionLevel.FAST -> 1
        CompressionLevel.NORMAL -> 3
        CompressionLevel.MAXIMUM -> 9
    }

    fun compressZstdSingle(sourceFile: File, outputFile: File, level: CompressionLevel) {
        val zLevel = zstdLevelFor(level)
        if (RustEngineBridge.createZstNativeOrFalse(sourceFile.absolutePath, outputFile.absolutePath, zLevel)) {
            return
        }
        BufferedInputStream(FileInputStream(sourceFile), 64 * 1024).use { input ->
            ZstdOutputStream(BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024), zLevel).use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        }
    }

    fun decompressZstdSingle(archiveFile: File, destDir: File): File {
        if (!destDir.exists()) destDir.mkdirs()
        val outName = archiveFile.name.removeSuffix(".zst").removeSuffix(".ZST").ifBlank { "decompressed_file" }
        val target = FileSystemEngine.resolveUniqueFile(destDir, outName)
        if (RustEngineBridge.extractZstNativeOrFalse(archiveFile.absolutePath, target.absolutePath)) {
            return target
        }
        ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)).use { input ->
            BufferedOutputStream(FileOutputStream(target), 64 * 1024).use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        }
        return target
    }

    fun readZstdSinglePreview(archiveFile: File, maxBytes: Int = 512 * 1024): ByteArray {
        ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var remaining = maxBytes
            while (remaining > 0) {
                val read = input.read(buf, 0, minOf(buf.size, remaining))
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
            return out.toByteArray()
        }
    }

    suspend fun testZstdSingle(archiveFile: File): ArchiveTestResult {
        return try {
            var total = 0L
            ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                }
            }
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.ZSTD,
                passed = true,
                entriesVerified = 1,
                totalUncompressedBytes = total,
                isEncrypted = false,
                message = "ZSTD frame verified (${FileSystemEngine.formatBytes(total)} uncompressed)."
            )
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.ZSTD,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "ZSTD stream check failed: ${e.message ?: "Corrupt frame"}"
            )
        }
    }

    // -------------------------------------------------------------------------
    // TAR.ZST (.tar.zst / .tzst)
    // -------------------------------------------------------------------------

    suspend fun createTarZst(
        sources: List<File>,
        outputFile: File,
        level: CompressionLevel,
        onProgress: (currentItem: String, processed: Int, total: Int) -> Unit
    ) {
        val allEntries = mutableListOf<Pair<File, String>>()
        for (src in sources) {
            collectTarSources(src, src.name, allEntries)
        }
        val total = allEntries.size.coerceAtLeast(1)
        val zLevel = zstdLevelFor(level)

        ZstdOutputStream(BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024), zLevel).use { zstOut ->
            TarArchiveOutputStream(zstOut).use { tar ->
                tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                allEntries.forEachIndexed { idx, (file, entryName) ->
                    currentCoroutineContext().ensureActive()
                    onProgress(entryName, idx + 1, total)
                    val normalized = if (file.isDirectory) "${entryName.trimEnd('/')}/" else entryName
                    val entry = TarArchiveEntry(file, normalized)
                    tar.putArchiveEntry(entry)
                    if (file.isFile) {
                        BufferedInputStream(FileInputStream(file), 64 * 1024).use { input ->
                            input.copyTo(tar, bufferSize = 64 * 1024)
                        }
                    }
                    tar.closeArchiveEntry()
                }
                tar.finish()
            }
        }
    }

    fun listTarZstEntries(archiveFile: File): List<ArchiveEntryItem> {
        val entries = mutableListOf<ArchiveEntryItem>()
        ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)).use { zstIn ->
            TarArchiveInputStream(zstIn).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                    if (clean.isNotEmpty()) {
                        entries += ArchiveEntryItem(
                            entryPath = clean,
                            name = clean.substringAfterLast('/'),
                            parentPath = clean.substringBeforeLast('/', ""),
                            isDirectory = entry.isDirectory,
                            uncompressedSize = entry.size.coerceAtLeast(0L),
                            compressedSize = entry.size.coerceAtLeast(0L),
                            crc32 = 0L,
                            isEncrypted = false,
                            lastModified = entry.lastModifiedDate?.time ?: archiveFile.lastModified()
                        )
                    }
                    entry = tar.nextEntry
                }
            }
        }
        return entries
    }

    suspend fun extractTarZst(
        archiveFile: File,
        destDir: File,
        selectedEntryPaths: Set<String>?,
        onProgress: (currentItem: String, processed: Int, total: Int) -> Unit
    ): Int {
        if (!destDir.exists()) destDir.mkdirs()
        var extracted = 0
        ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)).use { zstIn ->
            TarArchiveInputStream(zstIn).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    currentCoroutineContext().ensureActive()
                    val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                    if (clean.isNotEmpty()) {
                        val shouldExtract = selectedEntryPaths == null || selectedEntryPaths.any { sel ->
                            clean == sel || clean.startsWith("$sel/")
                        }
                        if (shouldExtract) {
                            extracted++
                            onProgress(clean, extracted, extracted)
                            val target = safeResolve(destDir, clean)
                            if (entry.isDirectory) {
                                target.mkdirs()
                            } else {
                                target.parentFile?.mkdirs()
                                BufferedOutputStream(FileOutputStream(target), 64 * 1024).use { out ->
                                    tar.copyTo(out, bufferSize = 64 * 1024)
                                }
                                entry.lastModifiedDate?.time?.let { target.setLastModified(it) }
                            }
                        }
                    }
                    entry = tar.nextEntry
                }
            }
        }
        return extracted
    }

    fun readTarZstEntryBytes(
        archiveFile: File,
        entryPath: String,
        maxBytes: Int = 512 * 1024
    ): ByteArray {
        val targetClean = entryPath.trimStart('/').trimEnd('/')
        ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)).use { zstIn ->
            TarArchiveInputStream(zstIn).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                    if (clean == targetClean) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var remaining = maxBytes
                        while (remaining > 0) {
                            val read = tar.read(buf, 0, minOf(buf.size, remaining))
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            remaining -= read
                        }
                        return out.toByteArray()
                    }
                    entry = tar.nextEntry
                }
            }
        }
        throw IOException("Entry not found in TAR.ZST: $entryPath")
    }

    suspend fun testTarZst(archiveFile: File): ArchiveTestResult {
        return try {
            var count = 0
            var totalBytes = 0L
            val scratch = ByteArray(16 * 1024)
            ZstdInputStream(BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)).use { zstIn ->
                TarArchiveInputStream(zstIn).use { tar ->
                    var entry = tar.nextEntry
                    while (entry != null) {
                        currentCoroutineContext().ensureActive()
                        count++
                        if (!entry.isDirectory) {
                            while (true) {
                                val read = tar.read(scratch)
                                if (read <= 0) break
                                totalBytes += read
                            }
                        }
                        entry = tar.nextEntry
                    }
                }
            }
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.TAR_ZST,
                passed = true,
                entriesVerified = count,
                totalUncompressedBytes = totalBytes,
                isEncrypted = false,
                message = "Verified $count TAR.ZST entries (${FileSystemEngine.formatBytes(totalBytes)})."
            )
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.TAR_ZST,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "TAR.ZST integrity check failed: ${e.message ?: "Corrupt stream"}"
            )
        }
    }

    private fun collectTarSources(file: File, baseName: String, out: MutableList<Pair<File, String>>) {
        out += file to baseName
        if (file.isDirectory) {
            file.listFiles()?.sortedBy { it.name.lowercase() }?.forEach { child ->
                collectTarSources(child, "$baseName/${child.name}", out)
            }
        }
    }

    private fun safeResolve(destDir: File, relativePath: String): File {
        val destCanonical = destDir.canonicalPath
        val candidate = File(destDir, relativePath)
        val canonical = candidate.canonicalPath
        if (canonical != destCanonical && !canonical.startsWith(destCanonical + File.separator)) {
            throw SecurityException("Blocked unsafe archive entry path: $relativePath")
        }
        return candidate
    }

    private class BoundedByteArrayOutputStream(private val maxBytes: Int) : ByteArrayOutputStream() {
        override fun write(b: Int) {
            if (count < maxBytes) super.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            val allowed = (maxBytes - count).coerceAtLeast(0)
            if (allowed > 0) {
                super.write(b, off, minOf(len, allowed))
            }
        }
    }

    private class CountingNullOutputStream : OutputStream() {
        var count: Long = 0L
            private set

        override fun write(b: Int) {
            count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            count += len
        }
    }
}
