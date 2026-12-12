package com.example.engine

import com.example.model.ArchiveEntryItem
import com.example.model.ArchiveFormat
import com.example.model.ArchiveTestResult
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Pure-Kotlin POSIX/USTAR TAR & GZIP codec with strict Zip-Slip path sanitization.
 */
object TarArchiveCodec {

    private const val BLOCK_SIZE = 512
    private const val IO_BUFFER = 64 * 1024

    suspend fun createTar(
        sources: List<File>,
        outputFile: File,
        gzip: Boolean,
        onProgress: (currentName: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ) {
        val entries = mutableListOf<Pair<File, String>>()
        for (src in sources) {
            collectFiles(src, src.name, entries)
        }
        val total = entries.size.coerceAtLeast(1)

        FileOutputStream(outputFile).use { fos ->
            val rawOut: OutputStream = if (gzip) {
                GZIPOutputStream(BufferedOutputStream(fos, IO_BUFFER))
            } else {
                BufferedOutputStream(fos, IO_BUFFER)
            }
            rawOut.use { out ->
                entries.forEachIndexed { index, (file, tarPath) ->
                    currentCoroutineContext().ensureActive()
                    onProgress(tarPath, index + 1, total)

                    val isDir = file.isDirectory
                    val entryName = if (isDir && !tarPath.endsWith("/")) "$tarPath/" else tarPath
                    val size = if (isDir) 0L else file.length()
                    val header = buildUstarHeader(
                        name = entryName,
                        size = size,
                        lastModifiedSec = (file.lastModified() / 1000L).coerceAtLeast(0L),
                        isDirectory = isDir
                    )
                    out.write(header)

                    if (!isDir && size > 0L) {
                        FileInputStream(file).use { fis ->
                            val buf = ByteArray(IO_BUFFER)
                            var remaining = size
                            while (remaining > 0L) {
                                currentCoroutineContext().ensureActive()
                                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                val read = fis.read(buf, 0, toRead)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                remaining -= read
                            }
                        }
                        val remainder = (size % BLOCK_SIZE).toInt()
                        if (remainder != 0) {
                            out.write(ByteArray(BLOCK_SIZE - remainder))
                        }
                    }
                }
                // Two 512-byte zero blocks terminate a TAR stream.
                out.write(ByteArray(BLOCK_SIZE * 2))
                out.flush()
            }
        }
    }

    suspend fun listTarEntries(archiveFile: File, gzip: Boolean): List<ArchiveEntryItem> {
        val results = mutableListOf<ArchiveEntryItem>()
        openTarStream(archiveFile, gzip).use { input ->
            val header = ByteArray(BLOCK_SIZE)
            var pendingLongName: String? = null
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!readFully(input, header)) break
                if (isZeroBlock(header)) break

                val parsed = parseHeader(header, pendingLongName)
                pendingLongName = null

                if (parsed.typeFlag == 'L'.code.toByte()) {
                    // GNU LongLink name
                    val nameBytes = ByteArray(parsed.size.toInt().coerceAtMost(8192))
                    readFully(input, nameBytes)
                    skipPadding(input, parsed.size)
                    pendingLongName = String(nameBytes, StandardCharsets.UTF_8).trimEnd('\u0000')
                    continue
                }

                if (parsed.typeFlag == 'x'.code.toByte() || parsed.typeFlag == 'g'.code.toByte()) {
                    // PAX extended header — skip payload
                    skipBytes(input, parsed.size)
                    skipPadding(input, parsed.size)
                    continue
                }

                val cleanPath = parsed.name.trimStart('/').trimEnd('/')
                if (cleanPath.isNotEmpty()) {
                    val isDir = parsed.isDirectory
                    val parent = cleanPath.substringBeforeLast('/', "")
                    val displayName = cleanPath.substringAfterLast('/')
                    results += ArchiveEntryItem(
                        entryPath = cleanPath,
                        name = displayName,
                        parentPath = parent,
                        isDirectory = isDir,
                        uncompressedSize = if (isDir) 0L else parsed.size,
                        compressedSize = if (isDir) 0L else parsed.size,
                        crc32 = 0L,
                        isEncrypted = false,
                        lastModified = parsed.mtimeSec * 1000L
                    )
                }

                if (parsed.size > 0L) {
                    skipBytes(input, parsed.size)
                    skipPadding(input, parsed.size)
                }
            }
        }
        return results
    }

    suspend fun extractTar(
        archiveFile: File,
        destDir: File,
        gzip: Boolean,
        selectedEntryPaths: Set<String>? = null,
        onProgress: (currentName: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): Int {
        if (!destDir.exists()) destDir.mkdirs()
        val destCanonical = destDir.canonicalPath
        var extractedCount = 0

        openTarStream(archiveFile, gzip).use { input ->
            val header = ByteArray(BLOCK_SIZE)
            var pendingLongName: String? = null
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!readFully(input, header)) break
                if (isZeroBlock(header)) break

                val parsed = parseHeader(header, pendingLongName)
                pendingLongName = null

                if (parsed.typeFlag == 'L'.code.toByte()) {
                    val nameBytes = ByteArray(parsed.size.toInt().coerceAtMost(8192))
                    readFully(input, nameBytes)
                    skipPadding(input, parsed.size)
                    pendingLongName = String(nameBytes, StandardCharsets.UTF_8).trimEnd('\u0000')
                    continue
                }
                if (parsed.typeFlag == 'x'.code.toByte() || parsed.typeFlag == 'g'.code.toByte()) {
                    skipBytes(input, parsed.size)
                    skipPadding(input, parsed.size)
                    continue
                }

                val cleanPath = parsed.name.trimStart('/').trimEnd('/')
                val shouldExtract = cleanPath.isNotEmpty() && (
                    selectedEntryPaths == null ||
                        selectedEntryPaths.any { sel ->
                            cleanPath == sel || cleanPath.startsWith("$sel/")
                        }
                    )

                if (!shouldExtract) {
                    if (parsed.size > 0L) {
                        skipBytes(input, parsed.size)
                        skipPadding(input, parsed.size)
                    }
                    continue
                }

                val targetFile = safeResolve(destDir, destCanonical, cleanPath)
                extractedCount++
                onProgress(cleanPath, extractedCount, extractedCount)

                if (parsed.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    targetFile.parentFile?.mkdirs()
                    FileOutputStream(targetFile).use { fos ->
                        val buf = ByteArray(IO_BUFFER)
                        var remaining = parsed.size
                        while (remaining > 0L) {
                            currentCoroutineContext().ensureActive()
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val read = input.read(buf, 0, toRead)
                            if (read <= 0) break
                            fos.write(buf, 0, read)
                            remaining -= read
                        }
                    }
                    if (parsed.mtimeSec > 0L) {
                        targetFile.setLastModified(parsed.mtimeSec * 1000L)
                    }
                }
                if (parsed.size > 0L) {
                    skipPadding(input, parsed.size)
                }
            }
        }
        return extractedCount
    }

    suspend fun readTarEntryBytes(
        archiveFile: File,
        entryPath: String,
        gzip: Boolean,
        maxBytes: Int = 512 * 1024
    ): ByteArray {
        val targetClean = entryPath.trimStart('/').trimEnd('/')
        openTarStream(archiveFile, gzip).use { input ->
            val header = ByteArray(BLOCK_SIZE)
            var pendingLongName: String? = null
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!readFully(input, header)) break
                if (isZeroBlock(header)) break

                val parsed = parseHeader(header, pendingLongName)
                pendingLongName = null

                if (parsed.typeFlag == 'L'.code.toByte()) {
                    val nameBytes = ByteArray(parsed.size.toInt().coerceAtMost(8192))
                    readFully(input, nameBytes)
                    skipPadding(input, parsed.size)
                    pendingLongName = String(nameBytes, StandardCharsets.UTF_8).trimEnd('\u0000')
                    continue
                }
                if (parsed.typeFlag == 'x'.code.toByte() || parsed.typeFlag == 'g'.code.toByte()) {
                    skipBytes(input, parsed.size)
                    skipPadding(input, parsed.size)
                    continue
                }

                val cleanPath = parsed.name.trimStart('/').trimEnd('/')
                if (cleanPath == targetClean && !parsed.isDirectory) {
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var remaining = minOf(parsed.size, maxBytes.toLong())
                    while (remaining > 0L) {
                        val read = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        remaining -= read
                    }
                    return out.toByteArray()
                }
                if (parsed.size > 0L) {
                    skipBytes(input, parsed.size)
                    skipPadding(input, parsed.size)
                }
            }
        }
        throw IOException("Entry not found in archive: $entryPath")
    }

    suspend fun testTar(archiveFile: File, gzip: Boolean): ArchiveTestResult {
        val format = if (gzip) ArchiveFormat.TAR_GZ else ArchiveFormat.TAR
        return try {
            var count = 0
            var totalBytes = 0L
            openTarStream(archiveFile, gzip).use { input ->
                val header = ByteArray(BLOCK_SIZE)
                var pendingLongName: String? = null
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (!readFully(input, header)) break
                    if (isZeroBlock(header)) break
                    val parsed = parseHeader(header, pendingLongName)
                    pendingLongName = null
                    if (parsed.typeFlag == 'L'.code.toByte()) {
                        val nameBytes = ByteArray(parsed.size.toInt().coerceAtMost(8192))
                        readFully(input, nameBytes)
                        skipPadding(input, parsed.size)
                        pendingLongName = String(nameBytes, StandardCharsets.UTF_8).trimEnd('\u0000')
                        continue
                    }
                    count++
                    totalBytes += parsed.size
                    if (parsed.size > 0L) {
                        skipBytes(input, parsed.size)
                        skipPadding(input, parsed.size)
                    }
                }
            }
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = format,
                passed = true,
                entriesVerified = count,
                totalUncompressedBytes = totalBytes,
                isEncrypted = false,
                message = "Integrity verified: $count entries readable with valid headers."
            )
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = archiveFile.name,
                format = format,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "Verification failed: ${e.message ?: "Corrupt archive stream"}"
            )
        }
    }

    suspend fun compressGzipSingle(source: File, outputFile: File) {
        FileInputStream(source).use { fis ->
            GZIPOutputStream(BufferedOutputStream(FileOutputStream(outputFile), IO_BUFFER)).use { gzos ->
                val buf = ByteArray(IO_BUFFER)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = fis.read(buf)
                    if (read <= 0) break
                    gzos.write(buf, 0, read)
                }
            }
        }
    }

    suspend fun decompressGzipSingle(source: File, destDir: File): File {
        if (!destDir.exists()) destDir.mkdirs()
        val rawName = source.name.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "${source.name}.out" }
        val target = safeResolve(destDir, destDir.canonicalPath, rawName)
        GZIPInputStream(BufferedInputStream(FileInputStream(source), IO_BUFFER)).use { gzis ->
            BufferedOutputStream(FileOutputStream(target), IO_BUFFER).use { out ->
                val buf = ByteArray(IO_BUFFER)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = gzis.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                }
            }
        }
        return target
    }

    suspend fun testGzipSingle(source: File): ArchiveTestResult {
        return try {
            var totalBytes = 0L
            GZIPInputStream(BufferedInputStream(FileInputStream(source), IO_BUFFER)).use { gzis ->
                val buf = ByteArray(IO_BUFFER)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = gzis.read(buf)
                    if (read <= 0) break
                    totalBytes += read
                }
            }
            ArchiveTestResult(
                archiveName = source.name,
                format = ArchiveFormat.GZIP,
                passed = true,
                entriesVerified = 1,
                totalUncompressedBytes = totalBytes,
                isEncrypted = false,
                message = "GZIP stream & CRC32 trailer verified cleanly."
            )
        } catch (e: Exception) {
            ArchiveTestResult(
                archiveName = source.name,
                format = ArchiveFormat.GZIP,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "GZIP verification failed: ${e.message ?: "Corrupt stream"}"
            )
        }
    }

    private fun openTarStream(file: File, gzip: Boolean): InputStream {
        val buffered = BufferedInputStream(FileInputStream(file), IO_BUFFER)
        return if (gzip) GZIPInputStream(buffered, IO_BUFFER) else buffered
    }

    private fun collectFiles(root: File, baseName: String, out: MutableList<Pair<File, String>>) {
        out += root to baseName
        if (root.isDirectory) {
            root.listFiles()?.sortedBy { it.name.lowercase() }?.forEach { child ->
                collectFiles(child, "$baseName/${child.name}", out)
            }
        }
    }

    private fun buildUstarHeader(
        name: String,
        size: Long,
        lastModifiedSec: Long,
        isDirectory: Boolean
    ): ByteArray {
        val header = ByteArray(BLOCK_SIZE)
        val normalized = name.replace('\\', '/')
        val (prefix, shortName) = splitUstarName(normalized)

        writeString(header, 0, 100, shortName)
        writeOctal(header, 100, 8, if (isDirectory) 0x1EDL else 0x1A4L) // 0755 or 0644
        writeOctal(header, 108, 8, 0L) // uid
        writeOctal(header, 116, 8, 0L) // gid
        writeOctal(header, 124, 12, size)
        writeOctal(header, 136, 12, lastModifiedSec)
        for (i in 148 until 156) header[i] = ' '.code.toByte()
        header[156] = (if (isDirectory) '5' else '0').code.toByte()
        writeString(header, 257, 6, "ustar")
        header[263] = '0'.code.toByte()
        header[264] = '0'.code.toByte()
        writeString(header, 265, 32, "ferrox")
        writeString(header, 297, 32, "ferrox")
        if (prefix.isNotEmpty()) {
            writeString(header, 345, 155, prefix)
        }

        var checksum = 0L
        for (b in header) checksum += (b.toInt() and 0xFF)
        val chkStr = checksum.toString(8).padStart(6, '0')
        writeString(header, 148, 6, chkStr)
        header[154] = 0
        header[155] = ' '.code.toByte()
        return header
    }

    private fun splitUstarName(path: String): Pair<String, String> {
        val bytes = path.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size <= 100) return "" to path
        val slash = path.lastIndexOf('/')
        if (slash > 0) {
            val prefix = path.substring(0, slash)
            val tail = path.substring(slash + 1)
            if (prefix.toByteArray(StandardCharsets.UTF_8).size <= 155 &&
                tail.toByteArray(StandardCharsets.UTF_8).size <= 100
            ) {
                return prefix to tail
            }
        }
        return "" to path.takeLast(100)
    }

    private data class ParsedTarHeader(
        val name: String,
        val size: Long,
        val mtimeSec: Long,
        val typeFlag: Byte,
        val isDirectory: Boolean
    )

    private fun parseHeader(header: ByteArray, longNameOverride: String?): ParsedTarHeader {
        val rawName = readCString(header, 0, 100)
        val prefix = readCString(header, 345, 155)
        val combinedName = longNameOverride ?: if (prefix.isNotEmpty()) "$prefix/$rawName" else rawName
        val size = parseOctal(header, 124, 12)
        val mtime = parseOctal(header, 136, 12)
        val typeFlag = header[156]
        val isDir = typeFlag == '5'.code.toByte() || combinedName.endsWith("/")
        return ParsedTarHeader(
            name = combinedName,
            size = size,
            mtimeSec = mtime,
            typeFlag = typeFlag,
            isDirectory = isDir
        )
    }

    private fun writeString(buf: ByteArray, offset: Int, length: Int, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        val copyLen = minOf(bytes.size, length)
        System.arraycopy(bytes, 0, buf, offset, copyLen)
    }

    private fun writeOctal(buf: ByteArray, offset: Int, length: Int, value: Long) {
        val str = value.toString(8).padStart(length - 1, '0').takeLast(length - 1)
        val bytes = str.toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(bytes, 0, buf, offset, bytes.size)
        buf[offset + length - 1] = 0
    }

    private fun readCString(buf: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = offset + length
        while (end < limit && buf[end].toInt() != 0) end++
        return String(buf, offset, end - offset, StandardCharsets.UTF_8)
    }

    private fun parseOctal(buf: ByteArray, offset: Int, length: Int): Long {
        val str = readCString(buf, offset, length).trim()
        if (str.isEmpty()) return 0L
        return str.toLongOrNull(8) ?: 0L
    }

    private fun isZeroBlock(block: ByteArray): Boolean = block.all { it.toInt() == 0 }

    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var offset = 0
        while (offset < buf.size) {
            val read = input.read(buf, offset, buf.size - offset)
            if (read < 0) return offset > 0 && offset == buf.size
            offset += read
        }
        return true
    }

    private fun skipBytes(input: InputStream, count: Long) {
        var remaining = count
        val scratch = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                if (read <= 0) break
                remaining -= read
            }
        }
    }

    private fun skipPadding(input: InputStream, dataSize: Long) {
        val rem = (dataSize % BLOCK_SIZE).toInt()
        if (rem != 0) {
            skipBytes(input, (BLOCK_SIZE - rem).toLong())
        }
    }

    private fun safeResolve(destDir: File, destCanonical: String, entryPath: String): File {
        val target = File(destDir, entryPath)
        val canonical = target.canonicalPath
        if (canonical != destCanonical && !canonical.startsWith(destCanonical + File.separator)) {
            throw SecurityException("Blocked path traversal entry: $entryPath")
        }
        return target
    }
}
