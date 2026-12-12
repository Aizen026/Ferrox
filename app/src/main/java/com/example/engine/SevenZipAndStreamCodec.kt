package com.example.engine

import com.example.model.ArchiveEntryItem
import com.example.model.ArchiveFormat
import com.example.model.ArchiveTestResult
import com.example.model.CompressionLevel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * High-speed codec for 7-Zip (.7z), BZip2 (.bz2 / .tar.bz2), and XZ (.xz / .tar.xz)
 * with strict Zip-Slip canonical path sanitization.
 */
object SevenZipAndStreamCodec {

    private const val IO_BUFFER = 64 * 1024

    // --- 7-Zip (.7z) ---

    suspend fun createSevenZ(
        sources: List<File>,
        outputFile: File,
        level: CompressionLevel,
        onProgress: (current: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ) {
        val allItems = mutableListOf<Pair<File, String>>()
        sources.forEach { src -> collectRecursive(src, src.name, allItems) }
        val total = allItems.size.coerceAtLeast(1)

        SevenZOutputFile(outputFile).use { sevenZ ->
            sevenZ.setContentCompression(
                when (level) {
                    CompressionLevel.STORE -> SevenZMethod.COPY
                    CompressionLevel.FAST -> SevenZMethod.DEFLATE
                    CompressionLevel.NORMAL -> SevenZMethod.LZMA2
                    CompressionLevel.MAXIMUM -> SevenZMethod.LZMA2
                }
            )
            val buf = ByteArray(IO_BUFFER)
            allItems.forEachIndexed { idx, (file, entryName) ->
                currentCoroutineContext().ensureActive()
                onProgress(entryName, idx + 1, total)
                val entry = sevenZ.createArchiveEntry(file, entryName)
                sevenZ.putArchiveEntry(entry)
                if (file.isFile) {
                    FileInputStream(file).use { fis ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = fis.read(buf)
                            if (read <= 0) break
                            sevenZ.write(buf, 0, read)
                        }
                    }
                }
                sevenZ.closeArchiveEntry()
            }
            sevenZ.finish()
        }
    }

    suspend fun listSevenZEntries(
        archiveFile: File,
        password: String? = null
    ): List<ArchiveEntryItem> {
        val result = mutableListOf<ArchiveEntryItem>()
        openSevenZ(archiveFile, password).use { sevenZ ->
            for (entry in sevenZ.entries) {
                currentCoroutineContext().ensureActive()
                val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                if (clean.isEmpty()) continue
                val parent = clean.substringBeforeLast('/', "")
                val name = clean.substringAfterLast('/')
                result += ArchiveEntryItem(
                    entryPath = clean,
                    name = name,
                    parentPath = parent,
                    isDirectory = entry.isDirectory,
                    uncompressedSize = entry.size.coerceAtLeast(0L),
                    compressedSize = entry.size.coerceAtLeast(0L),
                    crc32 = if (entry.hasCrc) entry.crcValue else 0L,
                    isEncrypted = !password.isNullOrEmpty(),
                    lastModified = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L
                )
            }
        }
        return result
    }

    suspend fun extractSevenZ(
        archiveFile: File,
        destDir: File,
        password: String? = null,
        selectedEntryPaths: Set<String>? = null,
        onProgress: (current: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): Int {
        if (!destDir.exists()) destDir.mkdirs()
        val destCanonical = destDir.canonicalPath
        var extracted = 0

        openSevenZ(archiveFile, password).use { sevenZ ->
            val buf = ByteArray(IO_BUFFER)
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = sevenZ.nextEntry ?: break
                val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                if (clean.isEmpty()) continue
                val shouldExtract = selectedEntryPaths == null || selectedEntryPaths.any { sel ->
                    clean == sel || clean.startsWith("$sel/")
                }
                if (!shouldExtract) continue

                val target = safeResolve(destDir, destCanonical, clean)
                extracted++
                onProgress(clean, extracted, extracted)
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = sevenZ.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                    }
                    if (entry.hasLastModifiedDate) {
                        target.setLastModified(entry.lastModifiedDate.time)
                    }
                }
            }
        }
        return extracted
    }

    suspend fun readSevenZEntryBytes(
        archiveFile: File,
        entryPath: String,
        password: String? = null,
        maxBytes: Int = 512 * 1024
    ): ByteArray {
        val targetClean = entryPath.trimStart('/').trimEnd('/')
        openSevenZ(archiveFile, password).use { sevenZ ->
            val buf = ByteArray(8192)
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = sevenZ.nextEntry ?: break
                val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                if (clean == targetClean && !entry.isDirectory) {
                    val out = ByteArrayOutputStream()
                    var remaining = maxBytes
                    while (remaining > 0) {
                        val read = sevenZ.read(buf, 0, minOf(buf.size, remaining))
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        remaining -= read
                    }
                    return out.toByteArray()
                }
            }
        }
        throw IOException("Entry not found in 7z archive: $entryPath")
    }

    suspend fun testSevenZ(archiveFile: File, password: String? = null): ArchiveTestResult {
        return try {
            var count = 0
            var totalBytes = 0L
            val buf = ByteArray(16 * 1024)
            openSevenZ(archiveFile, password).use { sevenZ ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = sevenZ.nextEntry ?: break
                    count++
                    if (!entry.isDirectory) {
                        while (true) {
                            val read = sevenZ.read(buf)
                            if (read <= 0) break
                            totalBytes += read
                        }
                    }
                }
            }
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.SEVEN_Z,
                passed = true,
                entriesVerified = count,
                totalUncompressedBytes = totalBytes,
                isEncrypted = !password.isNullOrEmpty(),
                message = "All $count entries in 7-Zip archive verified cleanly."
            )
        } catch (e: ArchivePasswordRequiredException) {
            throw e
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.SEVEN_Z,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = !password.isNullOrEmpty(),
                message = "7z verification failed: ${e.message ?: "Corrupt archive"}"
            )
        }
    }

    private fun openSevenZ(archiveFile: File, password: String?): SevenZFile {
        return try {
            val builder = SevenZFile.builder().setFile(archiveFile)
            if (!password.isNullOrEmpty()) {
                builder.setPassword(password.toCharArray())
            }
            builder.get()
        } catch (e: PasswordRequiredException) {
            throw ArchivePasswordRequiredException("7z archive requires a password.")
        } catch (e: IOException) {
            if (e.message?.contains("password", ignoreCase = true) == true) {
                throw ArchivePasswordRequiredException("Incorrect 7z password.")
            }
            throw e
        }
    }

    // --- TAR.BZ2 & TAR.XZ ---

    suspend fun createCompressedTar(
        sources: List<File>,
        outputFile: File,
        format: ArchiveFormat,
        onProgress: (current: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ) {
        val allItems = mutableListOf<Pair<File, String>>()
        sources.forEach { src -> collectRecursive(src, src.name, allItems) }
        val total = allItems.size.coerceAtLeast(1)

        FileOutputStream(outputFile).use { fos ->
            val compressedOut: OutputStream = when (format) {
                ArchiveFormat.TAR_BZ2 -> BZip2CompressorOutputStream(BufferedOutputStream(fos, IO_BUFFER))
                ArchiveFormat.TAR_XZ -> XZCompressorOutputStream(BufferedOutputStream(fos, IO_BUFFER))
                else -> BufferedOutputStream(fos, IO_BUFFER)
            }
            TarArchiveOutputStream(compressedOut).use { tarOut ->
                tarOut.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                tarOut.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                val buf = ByteArray(IO_BUFFER)
                allItems.forEachIndexed { idx, (file, pathInTar) ->
                    currentCoroutineContext().ensureActive()
                    onProgress(pathInTar, idx + 1, total)
                    val entry = TarArchiveEntry(file, pathInTar)
                    tarOut.putArchiveEntry(entry)
                    if (file.isFile) {
                        FileInputStream(file).use { fis ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = fis.read(buf)
                                if (read <= 0) break
                                tarOut.write(buf, 0, read)
                            }
                        }
                    }
                    tarOut.closeArchiveEntry()
                }
                tarOut.finish()
            }
        }
    }

    suspend fun listCompressedTarEntries(
        archiveFile: File,
        format: ArchiveFormat
    ): List<ArchiveEntryItem> {
        val result = mutableListOf<ArchiveEntryItem>()
        openCompressedTarInput(archiveFile, format).use { tarIn ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = tarIn.nextEntry ?: break
                val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                if (clean.isEmpty()) continue
                val parent = clean.substringBeforeLast('/', "")
                val name = clean.substringAfterLast('/')
                result += ArchiveEntryItem(
                    entryPath = clean,
                    name = name,
                    parentPath = parent,
                    isDirectory = entry.isDirectory,
                    uncompressedSize = entry.size.coerceAtLeast(0L),
                    compressedSize = entry.size.coerceAtLeast(0L),
                    crc32 = 0L,
                    isEncrypted = false,
                    lastModified = entry.lastModifiedDate?.time ?: 0L
                )
            }
        }
        return result
    }

    suspend fun extractCompressedTar(
        archiveFile: File,
        destDir: File,
        format: ArchiveFormat,
        selectedEntryPaths: Set<String>? = null,
        onProgress: (current: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): Int {
        if (!destDir.exists()) destDir.mkdirs()
        val destCanonical = destDir.canonicalPath
        var count = 0
        val buf = ByteArray(IO_BUFFER)
        openCompressedTarInput(archiveFile, format).use { tarIn ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = tarIn.nextEntry ?: break
                val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                if (clean.isEmpty()) continue
                val shouldExtract = selectedEntryPaths == null || selectedEntryPaths.any { sel ->
                    clean == sel || clean.startsWith("$sel/")
                }
                if (!shouldExtract) continue

                val target = safeResolve(destDir, destCanonical, clean)
                count++
                onProgress(clean, count, count)
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { out ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = tarIn.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                    }
                }
            }
        }
        return count
    }

    suspend fun readCompressedTarEntryBytes(
        archiveFile: File,
        entryPath: String,
        format: ArchiveFormat,
        maxBytes: Int = 512 * 1024
    ): ByteArray {
        val targetClean = entryPath.trimStart('/').trimEnd('/')
        openCompressedTarInput(archiveFile, format).use { tarIn ->
            val buf = ByteArray(8192)
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = tarIn.nextEntry ?: break
                val clean = entry.name.replace('\\', '/').trimStart('/').trimEnd('/')
                if (clean == targetClean && !entry.isDirectory) {
                    val out = ByteArrayOutputStream()
                    var remaining = maxBytes
                    while (remaining > 0) {
                        val read = tarIn.read(buf, 0, minOf(buf.size, remaining))
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        remaining -= read
                    }
                    return out.toByteArray()
                }
            }
        }
        throw IOException("Entry not found: $entryPath")
    }

    suspend fun testCompressedTar(archiveFile: File, format: ArchiveFormat): ArchiveTestResult {
        return try {
            var count = 0
            var total = 0L
            val buf = ByteArray(16 * 1024)
            openCompressedTarInput(archiveFile, format).use { tarIn ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = tarIn.nextEntry ?: break
                    count++
                    if (!entry.isDirectory) {
                        while (true) {
                            val read = tarIn.read(buf)
                            if (read <= 0) break
                            total += read
                        }
                    }
                }
            }
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = format,
                passed = true,
                entriesVerified = count,
                totalUncompressedBytes = total,
                isEncrypted = false,
                message = "Verified $count entries cleanly."
            )
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = format,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "Verification failed: ${e.message ?: "Corrupt stream"}"
            )
        }
    }

    // --- Single-stream BZIP2 / XZ ---

    suspend fun compressSingleStream(source: File, outputFile: File, format: ArchiveFormat) {
        FileInputStream(source).use { fis ->
            val out: OutputStream = when (format) {
                ArchiveFormat.BZIP2 -> BZip2CompressorOutputStream(BufferedOutputStream(FileOutputStream(outputFile), IO_BUFFER))
                ArchiveFormat.XZ -> XZCompressorOutputStream(BufferedOutputStream(FileOutputStream(outputFile), IO_BUFFER))
                else -> throw IOException("Unsupported stream format: $format")
            }
            out.use { stream ->
                val buf = ByteArray(IO_BUFFER)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = fis.read(buf)
                    if (read <= 0) break
                    stream.write(buf, 0, read)
                }
            }
        }
    }

    suspend fun decompressSingleStream(source: File, destDir: File, format: ArchiveFormat): File {
        if (!destDir.exists()) destDir.mkdirs()
        val suffix = ".${format.extension}"
        val rawName = source.name.removeSuffix(suffix).removeSuffix(suffix.uppercase()).ifBlank { "${source.name}.out" }
        val target = safeResolve(destDir, destDir.canonicalPath, rawName)
        openSingleStreamInput(source, format).use { input ->
            BufferedOutputStream(FileOutputStream(target), IO_BUFFER).use { out ->
                val buf = ByteArray(IO_BUFFER)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                }
            }
        }
        return target
    }

    suspend fun readSingleStreamPreview(source: File, format: ArchiveFormat, maxBytes: Int = 512 * 1024): ByteArray {
        openSingleStreamInput(source, format).use { input ->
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

    suspend fun testSingleStream(source: File, format: ArchiveFormat): ArchiveTestResult {
        return try {
            var total = 0L
            val buf = ByteArray(16 * 1024)
            openSingleStreamInput(source, format).use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                }
            }
            ArchiveTestResult(
                archiveName = source.name,
                format = format,
                passed = true,
                entriesVerified = 1,
                totalUncompressedBytes = total,
                isEncrypted = false,
                message = "${format.label} stream decompressed & verified cleanly."
            )
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = source.name,
                format = format,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "${format.label} verification failed: ${e.message ?: "Corrupt stream"}"
            )
        }
    }

    private fun openCompressedTarInput(file: File, format: ArchiveFormat): TarArchiveInputStream {
        val buffered = BufferedInputStream(FileInputStream(file), IO_BUFFER)
        val decompressed: InputStream = when (format) {
            ArchiveFormat.TAR_BZ2 -> BZip2CompressorInputStream(buffered)
            ArchiveFormat.TAR_XZ -> XZCompressorInputStream(buffered)
            else -> buffered
        }
        return TarArchiveInputStream(decompressed)
    }

    private fun openSingleStreamInput(file: File, format: ArchiveFormat): InputStream {
        val buffered = BufferedInputStream(FileInputStream(file), IO_BUFFER)
        return when (format) {
            ArchiveFormat.BZIP2 -> BZip2CompressorInputStream(buffered)
            ArchiveFormat.XZ -> XZCompressorInputStream(buffered)
            else -> throw IOException("Unsupported stream format: $format")
        }
    }

    private fun collectRecursive(root: File, basePath: String, out: MutableList<Pair<File, String>>) {
        out += root to basePath
        if (root.isDirectory) {
            root.listFiles()?.sortedBy { it.name.lowercase() }?.forEach { child ->
                collectRecursive(child, "$basePath/${child.name}", out)
            }
        }
    }

    private fun safeResolve(destDir: File, destCanonical: String, entryPath: String): File {
        val target = File(destDir, entryPath)
        val canonical = target.canonicalPath
        if (canonical != destCanonical && !canonical.startsWith(destCanonical + File.separator)) {
            throw SecurityException("Blocked unsafe path traversal entry: $entryPath")
        }
        return target
    }
}
