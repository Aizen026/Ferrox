package com.example.model

import androidx.compose.runtime.Immutable
import java.io.File

enum class FileCategory(val label: String) {
    FOLDER("Folders"),
    ARCHIVE("Archives"),
    IMAGE("Images"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    DOCUMENT("Documents"),
    CODE("Code & Text"),
    APK("Packages"),
    OTHER("Other")
}

enum class ArchiveFormat(val label: String, val extension: String) {
    ZIP("ZIP", "zip"),
    SEVEN_Z("7Z", "7z"),
    RAR("RAR", "rar"),
    TAR("TAR", "tar"),
    TAR_GZ("TAR.GZ", "tar.gz"),
    TAR_ZST("TAR.ZST", "tar.zst"),
    TAR_BZ2("TAR.BZ2", "tar.bz2"),
    TAR_XZ("TAR.XZ", "tar.xz"),
    GZIP("GZIP", "gz"),
    ZSTD("ZST", "zst"),
    BZIP2("BZIP2", "bz2"),
    XZ("XZ", "xz"),
    JAR("JAR", "jar"),
    APK("APK", "apk");

    val canCreate: Boolean
        get() = this != RAR && this != JAR && this != APK

    companion object {
        fun detect(fileName: String): ArchiveFormat? {
            val lower = fileName.lowercase()
            return when {
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> TAR_GZ
                lower.endsWith(".tar.zst") || lower.endsWith(".tzst") -> TAR_ZST
                lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") || lower.endsWith(".tbz") -> TAR_BZ2
                lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> TAR_XZ
                lower.endsWith(".7z") -> SEVEN_Z
                lower.endsWith(".rar") -> RAR
                lower.endsWith(".zip") -> ZIP
                lower.endsWith(".tar") -> TAR
                lower.endsWith(".gz") -> GZIP
                lower.endsWith(".zst") -> ZSTD
                lower.endsWith(".bz2") -> BZIP2
                lower.endsWith(".xz") -> XZ
                lower.endsWith(".jar") -> JAR
                lower.endsWith(".apk") -> APK
                else -> null
            }
        }
    }
}

enum class CompressionLevel(val label: String, val detail: String) {
    STORE("Store", "No compression · Instant"),
    FAST("Fast", "Low CPU · Quick pack"),
    NORMAL("Normal", "Balanced speed & ratio"),
    MAXIMUM("Maximum", "Smallest archive size")
}

enum class EncryptionMode(val label: String) {
    NONE("None"),
    AES_256("AES-256"),
    ZIP_CRYPTO("ZipCrypto")
}

enum class SplitVolumeOption(val label: String, val bytes: Long) {
    NONE("Single file", 0L),
    MB_10("10 MB", 10L * 1024L * 1024L),
    MB_50("50 MB", 50L * 1024L * 1024L),
    MB_100("100 MB", 100L * 1024L * 1024L),
    MB_700("700 MB", 700L * 1024L * 1024L)
}

enum class SortField(val label: String) {
    NAME("Name"),
    DATE("Modified"),
    SIZE("Size"),
    TYPE("Type")
}

enum class SortOrder(val label: String) {
    ASC("Ascending"),
    DESC("Descending")
}

enum class ViewMode(val label: String) {
    LIST("List"),
    GRID("Grid")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class AccentPalette(val label: String) {
    COPPER("Rust Copper"),
    EMERALD("Emerald Forge"),
    COBALT("Cobalt Steel"),
    OLED_BLACK("Pure OLED")
}

enum class RowDensity(val label: String) {
    COMFORTABLE("Comfortable"),
    COMPACT("Compact")
}

@Immutable
data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val extension: String,
    val category: FileCategory,
    val childCount: Int = -1,
    val permissions: String = "",
    val isHidden: Boolean = false,
    val archiveFormat: ArchiveFormat? = null,
    val formattedSize: String = "",
    val formattedMeta: String = "",
    val formattedCompactMeta: String = "",
    val supportsThumbnail: Boolean = false
) {
    val isArchive: Boolean get() = !isDirectory && archiveFormat != null
    val isApk: Boolean get() = !isDirectory && extension.equals("apk", ignoreCase = true)
    val file: File get() = File(path)
}

@Immutable
data class BrowserTab(
    val id: String,
    val currentDirPath: String,
    val canNavigateUp: Boolean = false,
    val files: List<FileItem> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    val searchCategoryFilter: FileCategory? = null,
    val searchResults: List<FileItem> = emptyList(),
    val isSearching: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false
) {
    val currentDir: File get() = File(currentDirPath)
    val title: String
        get() = when {
            currentDirPath.endsWith("/FerroxWorkspace") -> "Workspace"
            currentDirPath == "/storage/emulated/0" -> "Internal"
            else -> File(currentDirPath).name.ifBlank { "/" }
        }
}

@Immutable
data class BackgroundTask(
    val id: String,
    val title: String,
    val currentItem: String,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val progressFraction: Float = 0f,
    val isIndeterminate: Boolean = false
)

data class ArchiveEntryItem(
    val entryPath: String,
    val name: String,
    val parentPath: String,
    val isDirectory: Boolean,
    val uncompressedSize: Long,
    val compressedSize: Long,
    val crc32: Long,
    val isEncrypted: Boolean,
    val lastModified: Long
) {
    val compressionRatioPercent: Int
        get() = if (uncompressedSize <= 0L || compressedSize <= 0L) 0
        else (((uncompressedSize - compressedSize).toDouble() / uncompressedSize.toDouble()) * 100.0)
            .toInt()
            .coerceIn(0, 99)
}

data class CreateArchiveConfig(
    val archiveName: String,
    val format: ArchiveFormat,
    val compressionLevel: CompressionLevel,
    val encryptionMode: EncryptionMode = EncryptionMode.NONE,
    val password: String = "",
    val splitOption: SplitVolumeOption = SplitVolumeOption.NONE,
    val deleteSourceAfter: Boolean = false
)

data class ArchiveTestResult(
    val archiveName: String,
    val format: ArchiveFormat,
    val passed: Boolean,
    val entriesVerified: Int,
    val totalUncompressedBytes: Long,
    val isEncrypted: Boolean,
    val message: String
)

data class FileHashes(
    val crc32: String,
    val md5: String,
    val sha1: String,
    val sha256: String,
    val bytesProcessed: Long,
    val computedByRustJni: Boolean = false
)

data class ClipboardState(
    val sourcePaths: List<String> = emptyList(),
    val isCut: Boolean = false
) {
    val isEmpty: Boolean get() = sourcePaths.isEmpty()
    val count: Int get() = sourcePaths.size
}

data class CategoryStorageStat(
    val category: FileCategory,
    val bytes: Long,
    val fileCount: Int
)

data class StorageSummary(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val categories: List<CategoryStorageStat>,
    val largeFiles: List<FileItem>,
    val scannedRootLabel: String
)

data class QuickStorageRoot(
    val id: String,
    val label: String,
    val path: String,
    val subtitle: String
)

data class TrashItem(
    val id: String,
    val originalPath: String,
    val originalName: String,
    val trashedFilePath: String,
    val sizeBytes: Long,
    val deletedAtMillis: Long,
    val isDirectory: Boolean
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val files: List<FileItem>
) {
    val reclaimableBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class CleanerScanResult(
    val duplicateGroups: List<DuplicateGroup>,
    val emptyFolders: List<FileItem>,
    val scannedRootLabel: String
) {
    val totalReclaimableBytes: Long get() = duplicateGroups.sumOf { it.reclaimableBytes }
    val totalDuplicateCopies: Int get() = duplicateGroups.sumOf { (it.files.size - 1).coerceAtLeast(0) }
}

data class ApkInspectionInfo(
    val fileName: String,
    val filePath: String,
    val fileSize: Long,
    val appLabel: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>,
    val signingSha256: String
)

data class LanServerState(
    val isRunning: Boolean = false,
    val url: String = "",
    val port: Int = 8080,
    val rootPath: String = "",
    val recentLogs: List<String> = emptyList()
)
