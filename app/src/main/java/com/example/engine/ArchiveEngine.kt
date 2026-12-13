package com.example.engine

import com.example.model.ArchiveEntryItem
import com.example.model.ArchiveFormat
import com.example.model.ArchiveTestResult
import com.example.model.CompressionLevel
import com.example.model.CreateArchiveConfig
import com.example.model.EncryptionMode
import com.example.model.SplitVolumeOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel as Zip4jCompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class ArchivePasswordRequiredException(message: String = "Archive is encrypted and requires a password.") :
    IOException(message)

/**
 * ZArchiver-grade Archive Engine supporting ZIP (AES-256 / ZipCrypto / split volumes),
 * 7Z (LZMA2 / Deflate / Copy), TAR, TAR.GZ / TGZ, TAR.BZ2, TAR.XZ, GZIP, BZIP2, XZ, JAR, and APK
 * with strict Zip-Slip protection on every extraction.
 */
object ArchiveEngine {

    fun isEncryptedZip(archiveFile: File): Boolean {
        val format = ArchiveFormat.detect(archiveFile.name) ?: return false
        if (format != ArchiveFormat.ZIP && format != ArchiveFormat.JAR && format != ArchiveFormat.APK) {
            return false
        }
        return runCatching {
            ZipFile(archiveFile).use { it.isEncrypted }
        }.getOrDefault(false)
    }

    suspend fun listEntries(
        archiveFile: File,
        password: String? = null
    ): List<ArchiveEntryItem> = withContext(Dispatchers.IO) {
        val format = ArchiveFormat.detect(archiveFile.name)
            ?: throw IOException("Unsupported archive format: ${archiveFile.name}")

        val rawEntries = when (format) {
            ArchiveFormat.ZIP, ArchiveFormat.JAR, ArchiveFormat.APK -> {
                ZipFile(archiveFile, password?.takeIf { it.isNotEmpty() }?.toCharArray()).use { zip ->
                    zip.fileHeaders.mapNotNull { header ->
                        val clean = header.fileName.replace('\\', '/').trimStart('/').trimEnd('/')
                        if (clean.isEmpty()) return@mapNotNull null
                        val parent = clean.substringBeforeLast('/', "")
                        val name = clean.substringAfterLast('/')
                        ArchiveEntryItem(
                            entryPath = clean,
                            name = name,
                            parentPath = parent,
                            isDirectory = header.isDirectory,
                            uncompressedSize = header.uncompressedSize.coerceAtLeast(0L),
                            compressedSize = header.compressedSize.coerceAtLeast(0L),
                            crc32 = header.crc,
                            isEncrypted = header.isEncrypted,
                            lastModified = header.lastModifiedTimeEpoch
                        )
                    }
                }
            }
            ArchiveFormat.SEVEN_Z -> SevenZipAndStreamCodec.listSevenZEntries(archiveFile, password)
            ArchiveFormat.RAR -> RarZstdCodec.listRarEntries(archiveFile, password)
            ArchiveFormat.TAR -> TarArchiveCodec.listTarEntries(archiveFile, gzip = false)
            ArchiveFormat.TAR_GZ -> TarArchiveCodec.listTarEntries(archiveFile, gzip = true)
            ArchiveFormat.TAR_ZST -> RarZstdCodec.listTarZstEntries(archiveFile)
            ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ ->
                SevenZipAndStreamCodec.listCompressedTarEntries(archiveFile, format)
            ArchiveFormat.GZIP, ArchiveFormat.ZSTD, ArchiveFormat.BZIP2, ArchiveFormat.XZ -> {
                val suffix = ".${format.extension}"
                val innerName = archiveFile.name.removeSuffix(suffix).removeSuffix(suffix.uppercase())
                    .ifBlank { "payload" }
                listOf(
                    ArchiveEntryItem(
                        entryPath = innerName,
                        name = innerName,
                        parentPath = "",
                        isDirectory = false,
                        uncompressedSize = archiveFile.length(),
                        compressedSize = archiveFile.length(),
                        crc32 = 0L,
                        isEncrypted = false,
                        lastModified = archiveFile.lastModified()
                    )
                )
            }
        }
        synthesizeMissingDirectories(rawEntries)
    }

    private fun synthesizeMissingDirectories(entries: List<ArchiveEntryItem>): List<ArchiveEntryItem> {
        val byPath = LinkedHashMap<String, ArchiveEntryItem>()
        for (entry in entries) {
            byPath[entry.entryPath] = entry
        }
        for (entry in entries) {
            var parent = entry.parentPath
            while (parent.isNotEmpty() && !byPath.containsKey(parent)) {
                val grandParent = parent.substringBeforeLast('/', "")
                val name = parent.substringAfterLast('/')
                byPath[parent] = ArchiveEntryItem(
                    entryPath = parent,
                    name = name,
                    parentPath = grandParent,
                    isDirectory = true,
                    uncompressedSize = 0L,
                    compressedSize = 0L,
                    crc32 = 0L,
                    isEncrypted = entry.isEncrypted,
                    lastModified = entry.lastModified
                )
                parent = grandParent
            }
        }
        return byPath.values.sortedWith(
            compareByDescending<ArchiveEntryItem> { it.isDirectory }
                .thenBy { it.name.lowercase() }
        )
    }

    suspend fun createArchive(
        sources: List<File>,
        destinationDir: File,
        config: CreateArchiveConfig,
        onProgress: (currentItem: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        if (sources.isEmpty()) throw IOException("No source files selected for compression.")
        if (!destinationDir.exists()) destinationDir.mkdirs()

        val cleanBase = config.archiveName.trim().ifEmpty {
            if (sources.size == 1) sources.first().nameWithoutExtension.ifEmpty { sources.first().name }
            else "archive"
        }
        val expectedSuffix = ".${config.format.extension}"
        val finalName = if (cleanBase.lowercase().endsWith(expectedSuffix)) {
            cleanBase
        } else {
            "$cleanBase$expectedSuffix"
        }
        val outputFile = FileSystemEngine.resolveUniqueFile(destinationDir, finalName)

        when (config.format) {
            ArchiveFormat.ZIP, ArchiveFormat.JAR, ArchiveFormat.APK -> {
                val canUseRustZip = sources.size == 1 &&
                    config.encryptionMode == EncryptionMode.NONE &&
                    config.splitOption == SplitVolumeOption.NONE &&
                    config.compressionLevel == CompressionLevel.NORMAL
                val handledByRust = canUseRustZip &&
                    RustEngineBridge.createZipNativeOrFalse(sources.first().absolutePath, outputFile.absolutePath)
                if (handledByRust) {
                    onProgress(sources.first().name, 1, 1)
                } else {
                    createZipArchive(sources, outputFile, config, onProgress)
                }
            }
            ArchiveFormat.SEVEN_Z -> {
                SevenZipAndStreamCodec.createSevenZ(sources, outputFile, config.compressionLevel, onProgress)
            }
            ArchiveFormat.RAR -> {
                throw IOException("Creating proprietary RAR archives is not supported. Choose ZIP, 7Z, or TAR.ZST.")
            }
            ArchiveFormat.TAR -> {
                TarArchiveCodec.createTar(sources, outputFile, gzip = false, onProgress = onProgress)
            }
            ArchiveFormat.TAR_GZ -> {
                val handledByRust = sources.size == 1 &&
                    RustEngineBridge.createTarGzNativeOrFalse(sources.first().absolutePath, outputFile.absolutePath)
                if (!handledByRust) {
                    TarArchiveCodec.createTar(sources, outputFile, gzip = true, onProgress = onProgress)
                } else {
                    onProgress(sources.first().name, 1, 1)
                }
            }
            ArchiveFormat.TAR_ZST -> {
                RarZstdCodec.createTarZst(sources, outputFile, config.compressionLevel, onProgress)
            }
            ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ -> {
                SevenZipAndStreamCodec.createCompressedTar(sources, outputFile, config.format, onProgress)
            }
            ArchiveFormat.GZIP -> {
                val single = sources.first()
                if (single.isDirectory) {
                    val tgzFile = FileSystemEngine.resolveUniqueFile(
                        destinationDir,
                        "${cleanBase.removeSuffix(".gz")}.tar.gz"
                    )
                    TarArchiveCodec.createTar(sources, tgzFile, gzip = true, onProgress = onProgress)
                    if (config.deleteSourceAfter) sources.forEach { it.deleteRecursively() }
                    return@withContext tgzFile
                }
                onProgress(single.name, 1, 1)
                TarArchiveCodec.compressGzipSingle(single, outputFile)
            }
            ArchiveFormat.ZSTD -> {
                val single = sources.first()
                if (single.isDirectory) {
                    val tzstFile = FileSystemEngine.resolveUniqueFile(
                        destinationDir,
                        "${cleanBase.removeSuffix(".zst")}.tar.zst"
                    )
                    RarZstdCodec.createTarZst(sources, tzstFile, config.compressionLevel, onProgress)
                    if (config.deleteSourceAfter) sources.forEach { it.deleteRecursively() }
                    return@withContext tzstFile
                }
                onProgress(single.name, 1, 1)
                RarZstdCodec.compressZstdSingle(single, outputFile, config.compressionLevel)
            }
            ArchiveFormat.BZIP2, ArchiveFormat.XZ -> {
                val single = sources.first()
                if (single.isDirectory) {
                    val tarFmt = if (config.format == ArchiveFormat.BZIP2) ArchiveFormat.TAR_BZ2 else ArchiveFormat.TAR_XZ
                    val outTar = FileSystemEngine.resolveUniqueFile(destinationDir, "$cleanBase.${tarFmt.extension}")
                    SevenZipAndStreamCodec.createCompressedTar(sources, outTar, tarFmt, onProgress)
                    if (config.deleteSourceAfter) sources.forEach { it.deleteRecursively() }
                    return@withContext outTar
                }
                onProgress(single.name, 1, 1)
                SevenZipAndStreamCodec.compressSingleStream(single, outputFile, config.format)
            }
        }

        if (config.deleteSourceAfter) {
            sources.forEach { src ->
                if (src.canonicalPath != outputFile.canonicalPath) {
                    src.deleteRecursively()
                }
            }
        }
        outputFile
    }

    private suspend fun createZipArchive(
        sources: List<File>,
        outputFile: File,
        config: CreateArchiveConfig,
        onProgress: (currentItem: String, processed: Int, total: Int) -> Unit
    ) {
        val useEncryption = config.encryptionMode != EncryptionMode.NONE && config.password.isNotEmpty()
        val params = ZipParameters().apply {
            compressionMethod = if (config.compressionLevel == CompressionLevel.STORE) {
                CompressionMethod.STORE
            } else {
                CompressionMethod.DEFLATE
            }
            compressionLevel = when (config.compressionLevel) {
                CompressionLevel.STORE -> Zip4jCompressionLevel.NO_COMPRESSION
                CompressionLevel.FAST -> Zip4jCompressionLevel.FASTEST
                CompressionLevel.NORMAL -> Zip4jCompressionLevel.NORMAL
                CompressionLevel.MAXIMUM -> Zip4jCompressionLevel.ULTRA
            }
            isEncryptFiles = useEncryption
            if (useEncryption) {
                when (config.encryptionMode) {
                    EncryptionMode.AES_256 -> {
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                    EncryptionMode.ZIP_CRYPTO -> {
                        encryptionMethod = EncryptionMethod.ZIP_STANDARD
                    }
                    EncryptionMode.NONE -> Unit
                }
            }
        }

        val zipFile = if (useEncryption) {
            ZipFile(outputFile, config.password.toCharArray())
        } else {
            ZipFile(outputFile)
        }

        zipFile.use { zip ->
            val splitBytes = config.splitOption.bytes
            if (splitBytes > 0L && config.splitOption != SplitVolumeOption.NONE) {
                val flatFiles = mutableListOf<File>()
                sources.forEach { src ->
                    if (src.isDirectory) {
                        src.walkTopDown().filter { it.isFile }.forEach { flatFiles += it }
                    } else {
                        flatFiles += src
                    }
                }
                onProgress(outputFile.name, 1, flatFiles.size.coerceAtLeast(1))
                if (flatFiles.isNotEmpty()) {
                    zip.createSplitZipFile(flatFiles, params, true, splitBytes)
                }
            } else {
                val total = sources.size
                sources.forEachIndexed { idx, src ->
                    currentCoroutineContext().ensureActive()
                    onProgress(src.name, idx + 1, total)
                    if (src.isDirectory) {
                        zip.addFolder(src, params)
                    } else {
                        zip.addFile(src, params)
                    }
                }
            }
        }
    }

    suspend fun extractArchive(
        archiveFile: File,
        destDir: File,
        password: String? = null,
        selectedEntryPaths: Set<String>? = null,
        onProgress: (currentItem: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        val format = ArchiveFormat.detect(archiveFile.name)
            ?: throw IOException("Unsupported archive format: ${archiveFile.name}")
        if (!destDir.exists()) destDir.mkdirs()

        when (format) {
            ArchiveFormat.ZIP, ArchiveFormat.JAR, ArchiveFormat.APK -> {
                if (password.isNullOrEmpty() && selectedEntryPaths == null && !isEncryptedZip(archiveFile)) {
                    val nativeCount = RustEngineBridge.extractZipNativeOrNull(archiveFile.absolutePath, destDir.absolutePath)
                    if (nativeCount != null) {
                        onProgress(archiveFile.name, nativeCount, nativeCount)
                        return@withContext nativeCount
                    }
                }
                extractZipSafely(archiveFile, destDir, password, selectedEntryPaths, onProgress)
            }
            ArchiveFormat.SEVEN_Z -> {
                SevenZipAndStreamCodec.extractSevenZ(archiveFile, destDir, password, selectedEntryPaths, onProgress)
            }
            ArchiveFormat.RAR -> {
                RarZstdCodec.extractRar(archiveFile, destDir, password, selectedEntryPaths, onProgress)
            }
            ArchiveFormat.TAR -> {
                TarArchiveCodec.extractTar(archiveFile, destDir, gzip = false, selectedEntryPaths, onProgress)
            }
            ArchiveFormat.TAR_GZ -> {
                if (selectedEntryPaths == null) {
                    val nativeCount = RustEngineBridge.extractTarGzNativeOrNull(archiveFile.absolutePath, destDir.absolutePath)
                    if (nativeCount != null) {
                        onProgress(archiveFile.name, nativeCount, nativeCount)
                        return@withContext nativeCount
                    }
                }
                TarArchiveCodec.extractTar(archiveFile, destDir, gzip = true, selectedEntryPaths, onProgress)
            }
            ArchiveFormat.TAR_ZST -> {
                RarZstdCodec.extractTarZst(archiveFile, destDir, selectedEntryPaths, onProgress)
            }
            ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ -> {
                SevenZipAndStreamCodec.extractCompressedTar(archiveFile, destDir, format, selectedEntryPaths, onProgress)
            }
            ArchiveFormat.GZIP -> {
                onProgress(archiveFile.name, 1, 1)
                TarArchiveCodec.decompressGzipSingle(archiveFile, destDir)
                1
            }
            ArchiveFormat.ZSTD -> {
                onProgress(archiveFile.name, 1, 1)
                RarZstdCodec.decompressZstdSingle(archiveFile, destDir)
                1
            }
            ArchiveFormat.BZIP2, ArchiveFormat.XZ -> {
                onProgress(archiveFile.name, 1, 1)
                SevenZipAndStreamCodec.decompressSingleStream(archiveFile, destDir, format)
                1
            }
        }
    }

    private suspend fun extractZipSafely(
        archiveFile: File,
        destDir: File,
        password: String?,
        selectedEntryPaths: Set<String>?,
        onProgress: (currentItem: String, processed: Int, total: Int) -> Unit
    ): Int {
        val destCanonical = destDir.canonicalPath
        val zip = if (!password.isNullOrEmpty()) {
            ZipFile(archiveFile, password.toCharArray())
        } else {
            ZipFile(archiveFile)
        }

        return try {
            zip.use { z ->
                if (z.isEncrypted && password.isNullOrEmpty()) {
                    throw ArchivePasswordRequiredException()
                }
                val headers = z.fileHeaders.filter { header ->
                    val clean = header.fileName.replace('\\', '/').trimStart('/').trimEnd('/')
                    if (clean.isEmpty()) return@filter false
                    selectedEntryPaths == null || selectedEntryPaths.any { sel ->
                        clean == sel || clean.startsWith("$sel/")
                    }
                }
                headers.forEach { header ->
                    val clean = header.fileName.replace('\\', '/').trimStart('/')
                    val candidate = File(destDir, clean)
                    val canonical = candidate.canonicalPath
                    if (canonical != destCanonical && !canonical.startsWith(destCanonical + File.separator)) {
                        throw SecurityException("Blocked unsafe ZIP entry path: ${header.fileName}")
                    }
                }

                val total = headers.size.coerceAtLeast(1)
                headers.forEachIndexed { idx, header ->
                    currentCoroutineContext().ensureActive()
                    onProgress(header.fileName, idx + 1, total)
                    z.extractFile(header, destDir.absolutePath)
                }
                headers.size
            }
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) {
                throw ArchivePasswordRequiredException("Incorrect archive password.")
            }
            throw e
        }
    }

    suspend fun readEntryPreviewBytes(
        archiveFile: File,
        entryPath: String,
        password: String? = null,
        maxBytes: Int = 512 * 1024
    ): ByteArray = withContext(Dispatchers.IO) {
        val format = ArchiveFormat.detect(archiveFile.name)
            ?: throw IOException("Unsupported archive format")
        when (format) {
            ArchiveFormat.ZIP, ArchiveFormat.JAR, ArchiveFormat.APK -> {
                val zip = if (!password.isNullOrEmpty()) {
                    ZipFile(archiveFile, password.toCharArray())
                } else {
                    ZipFile(archiveFile)
                }
                zip.use { z ->
                    if (z.isEncrypted && password.isNullOrEmpty()) {
                        throw ArchivePasswordRequiredException()
                    }
                    val targetClean = entryPath.trimStart('/').trimEnd('/')
                    val header = z.fileHeaders.firstOrNull {
                        it.fileName.replace('\\', '/').trimStart('/').trimEnd('/') == targetClean
                    } ?: throw IOException("Entry not found: $entryPath")

                    z.getInputStream(header).use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var remaining = maxBytes
                        while (remaining > 0) {
                            val read = input.read(buf, 0, minOf(buf.size, remaining))
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            remaining -= read
                        }
                        out.toByteArray()
                    }
                }
            }
            ArchiveFormat.SEVEN_Z -> SevenZipAndStreamCodec.readSevenZEntryBytes(archiveFile, entryPath, password, maxBytes)
            ArchiveFormat.RAR -> RarZstdCodec.readRarEntryBytes(archiveFile, entryPath, password, maxBytes)
            ArchiveFormat.TAR -> TarArchiveCodec.readTarEntryBytes(archiveFile, entryPath, gzip = false, maxBytes = maxBytes)
            ArchiveFormat.TAR_GZ -> TarArchiveCodec.readTarEntryBytes(archiveFile, entryPath, gzip = true, maxBytes = maxBytes)
            ArchiveFormat.TAR_ZST -> RarZstdCodec.readTarZstEntryBytes(archiveFile, entryPath, maxBytes)
            ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ ->
                SevenZipAndStreamCodec.readCompressedTarEntryBytes(archiveFile, entryPath, format, maxBytes)
            ArchiveFormat.GZIP -> {
                java.util.zip.GZIPInputStream(archiveFile.inputStream().buffered()).use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var remaining = maxBytes
                    while (remaining > 0) {
                        val read = input.read(buf, 0, minOf(buf.size, remaining))
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        remaining -= read
                    }
                    out.toByteArray()
                }
            }
            ArchiveFormat.ZSTD -> RarZstdCodec.readZstdSinglePreview(archiveFile, maxBytes)
            ArchiveFormat.BZIP2, ArchiveFormat.XZ ->
                SevenZipAndStreamCodec.readSingleStreamPreview(archiveFile, format, maxBytes)
        }
    }

    suspend fun removeEntriesFromZip(
        archiveFile: File,
        entryPaths: Set<String>,
        password: String? = null
    ) = withContext(Dispatchers.IO) {
        val zip = if (!password.isNullOrEmpty()) {
            ZipFile(archiveFile, password.toCharArray())
        } else {
            ZipFile(archiveFile)
        }
        zip.use { z ->
            val matching = z.fileHeaders.filter { header ->
                val clean = header.fileName.replace('\\', '/').trimStart('/').trimEnd('/')
                entryPaths.any { sel -> clean == sel || clean.startsWith("$sel/") }
            }
            matching.forEach { z.removeFile(it) }
        }
    }

    suspend fun addFilesToZip(
        archiveFile: File,
        filesToAdd: List<File>,
        targetFolderInsideZip: String = "",
        password: String? = null
    ) = withContext(Dispatchers.IO) {
        val zip = if (!password.isNullOrEmpty()) {
            ZipFile(archiveFile, password.toCharArray())
        } else {
            ZipFile(archiveFile)
        }
        val params = ZipParameters().apply {
            compressionMethod = CompressionMethod.DEFLATE
            compressionLevel = Zip4jCompressionLevel.NORMAL
            if (targetFolderInsideZip.isNotBlank()) {
                rootFolderNameInZip = targetFolderInsideZip.trim('/')
            }
            if (!password.isNullOrEmpty()) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }
        zip.use { z ->
            filesToAdd.forEach { file ->
                if (file.isDirectory) z.addFolder(file, params) else z.addFile(file, params)
            }
        }
    }

    suspend fun testArchive(
        archiveFile: File,
        password: String? = null
    ): ArchiveTestResult = withContext(Dispatchers.IO) {
        val format = ArchiveFormat.detect(archiveFile.name)
            ?: return@withContext ArchiveTestResult(
                archiveName = archiveFile.name,
                format = ArchiveFormat.ZIP,
                passed = false,
                entriesVerified = 0,
                totalUncompressedBytes = 0L,
                isEncrypted = false,
                message = "Unsupported archive format."
            )

        when (format) {
            ArchiveFormat.ZIP, ArchiveFormat.JAR, ArchiveFormat.APK -> {
                try {
                    val zip = if (!password.isNullOrEmpty()) {
                        ZipFile(archiveFile, password.toCharArray())
                    } else {
                        ZipFile(archiveFile)
                    }
                    zip.use { z ->
                        if (z.isEncrypted && password.isNullOrEmpty()) {
                            throw ArchivePasswordRequiredException()
                        }
                        val headers = z.fileHeaders
                        var totalBytes = 0L
                        val scratch = ByteArray(16 * 1024)
                        headers.forEach { header ->
                            currentCoroutineContext().ensureActive()
                            if (!header.isDirectory) {
                                z.getInputStream(header).use { stream ->
                                    while (true) {
                                        val read = stream.read(scratch)
                                        if (read <= 0) break
                                        totalBytes += read
                                    }
                                }
                            }
                        }
                        ArchiveTestResult(
                            archiveName = archiveFile.name,
                            format = format,
                            passed = true,
                            entriesVerified = headers.size,
                            totalUncompressedBytes = totalBytes,
                            isEncrypted = z.isEncrypted,
                            message = "All ${headers.size} entries passed CRC32 & stream verification."
                        )
                    }
                } catch (e: ArchivePasswordRequiredException) {
                    throw e
                } catch (e: ZipException) {
                    if (e.type == ZipException.Type.WRONG_PASSWORD) {
                        throw ArchivePasswordRequiredException("Incorrect archive password.")
                    }
                    ArchiveTestResult(
                        archiveName = archiveFile.name,
                        format = format,
                        passed = false,
                        entriesVerified = 0,
                        totalUncompressedBytes = 0L,
                        isEncrypted = isEncryptedZip(archiveFile),
                        message = "Archive check failed: ${e.message ?: "Corrupt entry"}"
                    )
                } catch (e: Exception) {
                    ArchiveTestResult(
                        archiveName = archiveFile.name,
                        format = format,
                        passed = false,
                        entriesVerified = 0,
                        totalUncompressedBytes = 0L,
                        isEncrypted = false,
                        message = "Archive check failed: ${e.message ?: "Unexpected error"}"
                    )
                }
            }
            ArchiveFormat.SEVEN_Z -> SevenZipAndStreamCodec.testSevenZ(archiveFile, password)
            ArchiveFormat.RAR -> RarZstdCodec.testRar(archiveFile, password)
            ArchiveFormat.TAR -> TarArchiveCodec.testTar(archiveFile, gzip = false)
            ArchiveFormat.TAR_GZ -> TarArchiveCodec.testTar(archiveFile, gzip = true)
            ArchiveFormat.TAR_ZST -> RarZstdCodec.testTarZst(archiveFile)
            ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ ->
                SevenZipAndStreamCodec.testCompressedTar(archiveFile, format)
            ArchiveFormat.GZIP -> TarArchiveCodec.testGzipSingle(archiveFile)
            ArchiveFormat.ZSTD -> RarZstdCodec.testZstdSingle(archiveFile)
            ArchiveFormat.BZIP2, ArchiveFormat.XZ ->
                SevenZipAndStreamCodec.testSingleStream(archiveFile, format)
        }
    }

    /**
     * Converts an archive from one supported format (e.g. RAR, ZIP, 7Z, TAR.GZ) into another
     * by unpacking into a temporary staging directory and re-packing cleanly.
     */
    suspend fun convertArchive(
        sourceArchive: File,
        destDir: File,
        targetConfig: CreateArchiveConfig,
        sourcePassword: String? = null,
        onProgress: (currentItem: String, processed: Int, total: Int) -> Unit = { _, _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        val tempRoot = File(destDir, ".ferrox_convert_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            onProgress("Unpacking ${sourceArchive.name}", 1, 2)
            extractArchive(
                archiveFile = sourceArchive,
                destDir = tempRoot,
                password = sourcePassword,
                onProgress = { name, p, t -> onProgress("Unpacking $name", p, t * 2) }
            )
            val extractedChildren = tempRoot.listFiles()?.toList().orEmpty()
            if (extractedChildren.isEmpty()) {
                throw IOException("Source archive '${sourceArchive.name}' is empty.")
            }
            onProgress("Repacking as ${targetConfig.format.label}", 1, 2)
            val repacked = createArchive(
                sources = extractedChildren,
                destinationDir = destDir,
                config = targetConfig.copy(deleteSourceAfter = false),
                onProgress = { name, p, t -> onProgress("Packing $name", t + p, t * 2) }
            )
            if (targetConfig.deleteSourceAfter && sourceArchive.canonicalPath != repacked.canonicalPath) {
                sourceArchive.delete()
            }
            repacked
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
