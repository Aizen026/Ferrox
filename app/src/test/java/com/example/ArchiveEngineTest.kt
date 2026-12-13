package com.example

import com.example.engine.ArchiveEngine
import com.example.engine.ArchivePasswordRequiredException
import com.example.engine.FileSystemEngine
import com.example.model.ArchiveFormat
import com.example.model.CompressionLevel
import com.example.model.CreateArchiveConfig
import com.example.model.EncryptionMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ArchiveEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun zipCreateBrowseTestAndExtractRoundTrip() = runBlocking {
        val srcDir = tempFolder.newFolder("project")
        val fileA = File(srcDir, "main.rs").apply { writeText("fn main() { println!(\"Ferrox\"); }") }
        val nested = File(srcDir, "docs").apply { mkdirs() }
        val fileB = File(nested, "readme.md").apply { writeText("# Ferrox Archiver") }
        val outDir = tempFolder.newFolder("out")

        val archive = ArchiveEngine.createArchive(
            sources = listOf(srcDir),
            destinationDir = outDir,
            config = CreateArchiveConfig(
                archiveName = "release",
                format = ArchiveFormat.ZIP,
                compressionLevel = CompressionLevel.NORMAL
            )
        )
        assertTrue(archive.exists())
        assertTrue(archive.name.endsWith(".zip"))

        val entries = ArchiveEngine.listEntries(archive)
        assertTrue(entries.any { it.name == "main.rs" })
        assertTrue(entries.any { it.name == "readme.md" })

        val testResult = ArchiveEngine.testArchive(archive)
        assertTrue(testResult.passed)
        assertFalse(testResult.isEncrypted)

        val preview = String(ArchiveEngine.readEntryPreviewBytes(archive, "project/main.rs"))
        assertEquals(fileA.readText(), preview)

        val extractDir = tempFolder.newFolder("extracted")
        ArchiveEngine.extractArchive(archive, extractDir)
        assertEquals(fileA.readText(), File(extractDir, "project/main.rs").readText())
        assertEquals(fileB.readText(), File(extractDir, "project/docs/readme.md").readText())
    }

    @Test
    fun encryptedAesZipRequiresPasswordAndExtractsWithPassword() = runBlocking {
        val secretFile = tempFolder.newFile("vault.txt").apply { writeText("top-secret-payload") }
        val outDir = tempFolder.newFolder("enc_out")

        val archive = ArchiveEngine.createArchive(
            sources = listOf(secretFile),
            destinationDir = outDir,
            config = CreateArchiveConfig(
                archiveName = "locked",
                format = ArchiveFormat.ZIP,
                compressionLevel = CompressionLevel.MAXIMUM,
                encryptionMode = EncryptionMode.AES_256,
                password = "ferrox-password-256"
            )
        )

        assertTrue(ArchiveEngine.isEncryptedZip(archive))

        var passwordErrorThrown = false
        try {
            ArchiveEngine.extractArchive(archive, tempFolder.newFolder("fail_extract"))
        } catch (_: ArchivePasswordRequiredException) {
            passwordErrorThrown = true
        }
        assertTrue(passwordErrorThrown)

        val okDir = tempFolder.newFolder("ok_extract")
        ArchiveEngine.extractArchive(archive, okDir, password = "ferrox-password-256")
        assertEquals("top-secret-payload", File(okDir, "vault.txt").readText())
    }

    @Test
    fun tarGzCreateBrowseTestAndExtractRoundTrip() = runBlocking {
        val srcDir = tempFolder.newFolder("bundle")
        File(srcDir, "config.toml").writeText("edition = \"2021\"\n")
        val outDir = tempFolder.newFolder("tgz_out")

        val tgz = ArchiveEngine.createArchive(
            sources = listOf(srcDir),
            destinationDir = outDir,
            config = CreateArchiveConfig(
                archiveName = "backup",
                format = ArchiveFormat.TAR_GZ,
                compressionLevel = CompressionLevel.NORMAL
            )
        )
        assertTrue(tgz.name.endsWith(".tar.gz"))

        val entries = ArchiveEngine.listEntries(tgz)
        assertTrue(entries.any { it.name == "config.toml" })

        val testResult = ArchiveEngine.testArchive(tgz)
        assertTrue(testResult.passed)

        val extractDir = tempFolder.newFolder("tgz_extracted")
        ArchiveEngine.extractArchive(tgz, extractDir)
        assertEquals("edition = \"2021\"\n", File(extractDir, "bundle/config.toml").readText())
    }

    @Test
    fun checksumCalculatorProducesAccurateHashes() = runBlocking {
        val sample = tempFolder.newFile("hash_test.txt").apply { writeText("ferrox") }
        val hashes = FileSystemEngine.computeHashes(sample)
        assertEquals(6L, hashes.bytesProcessed)
        assertEquals(8, hashes.crc32.length)
        assertEquals(32, hashes.md5.length)
        assertEquals(40, hashes.sha1.length)
        assertEquals(64, hashes.sha256.length)
    }

    @Test
    fun sevenZipLzma2RoundTrip() = runBlocking {
        val srcDir = tempFolder.newFolder("src7z")
        File(srcDir, "lib.rs").writeText("pub fn fast() -> u32 { 42 }")
        val outDir = tempFolder.newFolder("out7z")

        val archive = ArchiveEngine.createArchive(
            sources = listOf(srcDir),
            destinationDir = outDir,
            config = CreateArchiveConfig(
                archiveName = "ferrox",
                format = ArchiveFormat.SEVEN_Z,
                compressionLevel = CompressionLevel.NORMAL
            )
        )
        assertTrue(archive.name.endsWith(".7z"))

        val entries = ArchiveEngine.listEntries(archive)
        assertTrue(entries.any { it.name == "lib.rs" })

        val testResult = ArchiveEngine.testArchive(archive)
        assertTrue(testResult.passed)

        val preview = String(ArchiveEngine.readEntryPreviewBytes(archive, "src7z/lib.rs"))
        assertEquals("pub fn fast() -> u32 { 42 }", preview)

        val extractDir = tempFolder.newFolder("extract7z")
        ArchiveEngine.extractArchive(archive, extractDir)
        assertEquals("pub fn fast() -> u32 { 42 }", File(extractDir, "src7z/lib.rs").readText())
    }

    @Test
    fun tarXzAndTarBz2RoundTrip() = runBlocking {
        val src = tempFolder.newFile("Cargo.toml").apply { writeText("[package]\nname = \"ferrox\"\n") }
        val outDir = tempFolder.newFolder("out_tar")

        for (fmt in listOf(ArchiveFormat.TAR_XZ, ArchiveFormat.TAR_BZ2)) {
            val archive = ArchiveEngine.createArchive(
                sources = listOf(src),
                destinationDir = outDir,
                config = CreateArchiveConfig(
                    archiveName = "pkg_${fmt.name.lowercase()}",
                    format = fmt,
                    compressionLevel = CompressionLevel.NORMAL
                )
            )
            val testResult = ArchiveEngine.testArchive(archive)
            assertTrue(testResult.passed)

            val extractDir = tempFolder.newFolder("ext_${fmt.name.lowercase()}")
            ArchiveEngine.extractArchive(archive, extractDir)
            assertEquals("[package]\nname = \"ferrox\"\n", File(extractDir, "Cargo.toml").readText())
        }
    }

    @Test
    fun batchRenameNumbersSelectedFilesCleanly() = runBlocking {
        val dir = tempFolder.newFolder("batch")
        val f1 = File(dir, "a.txt").apply { writeText("1") }
        val f2 = File(dir, "b.txt").apply { writeText("2") }

        val renamed = FileSystemEngine.batchRename(listOf(f1, f2), prefix = "note")
        assertEquals(2, renamed)
        assertTrue(File(dir, "note_01.txt").exists())
        assertTrue(File(dir, "note_02.txt").exists())
    }

    @Test
    fun zstdAndTarZstRoundTrip() = runBlocking {
        val srcDir = tempFolder.newFolder("zst_src")
        val sample = File(srcDir, "payload.rs").apply { writeText("fn zstd_fast() -> &'static str { \"ferrox-zstd\" }") }
        val outDir = tempFolder.newFolder("zst_out")

        // Single .zst stream
        val zstFile = ArchiveEngine.createArchive(
            sources = listOf(sample),
            destinationDir = outDir,
            config = CreateArchiveConfig(
                archiveName = "payload.rs",
                format = ArchiveFormat.ZSTD,
                compressionLevel = CompressionLevel.NORMAL
            )
        )
        assertTrue(zstFile.name.endsWith(".zst"))
        assertTrue(ArchiveEngine.testArchive(zstFile).passed)
        val zstExtractDir = tempFolder.newFolder("zst_ext")
        ArchiveEngine.extractArchive(zstFile, zstExtractDir)
        assertEquals(sample.readText(), File(zstExtractDir, "payload.rs").readText())

        // .tar.zst folder archive
        val tzstFile = ArchiveEngine.createArchive(
            sources = listOf(srcDir),
            destinationDir = outDir,
            config = CreateArchiveConfig(
                archiveName = "bundle",
                format = ArchiveFormat.TAR_ZST,
                compressionLevel = CompressionLevel.FAST
            )
        )
        assertTrue(tzstFile.name.endsWith(".tar.zst"))
        assertTrue(ArchiveEngine.listEntries(tzstFile).any { it.name == "payload.rs" })
        assertTrue(ArchiveEngine.testArchive(tzstFile).passed)
        val tzstExtractDir = tempFolder.newFolder("tzst_ext")
        ArchiveEngine.extractArchive(tzstFile, tzstExtractDir)
        assertEquals(sample.readText(), File(tzstExtractDir, "zst_src/payload.rs").readText())
    }

    @Test
    fun convertZipArchiveToSevenZipCleanly() = runBlocking {
        val src = tempFolder.newFile("convert_me.txt").apply { writeText("ferrox-convert-test") }
        val outDir = tempFolder.newFolder("convert_out")
        val zipFile = ArchiveEngine.createArchive(
            sources = listOf(src),
            destinationDir = outDir,
            config = CreateArchiveConfig("origin", ArchiveFormat.ZIP, CompressionLevel.NORMAL)
        )

        val converted = ArchiveEngine.convertArchive(
            sourceArchive = zipFile,
            destDir = outDir,
            targetConfig = CreateArchiveConfig("converted", ArchiveFormat.SEVEN_Z, CompressionLevel.NORMAL)
        )
        assertTrue(converted.exists())
        assertTrue(converted.name.endsWith(".7z"))
        assertTrue(ArchiveEngine.testArchive(converted).passed)
        val extDir = tempFolder.newFolder("convert_ext")
        ArchiveEngine.extractArchive(converted, extDir)
        assertEquals("ferrox-convert-test", File(extDir, "convert_me.txt").readText())
    }

    @Test
    fun cleanerFindsExactDuplicatesAndEmptyFolders() = runBlocking {
        val scanRoot = tempFolder.newFolder("clean_root")
        File(scanRoot, "empty_sub").mkdirs()
        File(scanRoot, "doc1.txt").writeText("identical-ferrox-bytes-123456")
        File(scanRoot, "doc2.txt").writeText("identical-ferrox-bytes-123456")
        File(scanRoot, "unique.txt").writeText("different-content")

        val result = com.example.engine.CleanerEngine.scanForDuplicatesAndEmptyFolders(scanRoot, "Test")
        assertEquals(1, result.duplicateGroups.size)
        assertEquals(2, result.duplicateGroups.first().files.size)
        assertEquals(1, result.emptyFolders.size)
        assertEquals("empty_sub", result.emptyFolders.first().name)
    }

    @Test
    fun lanServerQrMatrixGeneratesValidSquareBitGrid() {
        val qr = com.example.engine.LanFileServer.generateQrMatrix("http://192.168.1.42:8080")
        assertTrue(qr != null)
        assertTrue(qr!!.size >= 21)
        assertEquals(qr.size * qr.size, qr.bits.size)
        assertTrue(qr.bits.any { it })
    }
}
