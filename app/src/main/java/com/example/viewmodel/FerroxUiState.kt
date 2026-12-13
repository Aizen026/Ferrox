package com.example.viewmodel

import com.example.data.UserPreferences
import com.example.model.ApkInspectionInfo
import com.example.model.ArchiveEntryItem
import com.example.model.ArchiveFormat
import com.example.model.ArchiveTestResult
import com.example.model.BackgroundTask
import com.example.model.BrowserTab
import com.example.model.CleanerScanResult
import com.example.model.ClipboardState
import com.example.model.FileCategory
import com.example.model.FileHashes
import com.example.model.FileItem
import com.example.model.LanServerState
import com.example.model.QuickStorageRoot
import com.example.model.StorageSummary
import com.example.model.TrashItem
import java.io.File

enum class FerroxTab(val label: String) {
    FILES("Files"),
    ARCHIVES("Archives"),
    STORAGE("Storage"),
    SETTINGS("Settings")
}

data class ArchiveBrowserState(
    val archiveFile: File,
    val format: ArchiveFormat,
    val allEntries: List<ArchiveEntryItem> = emptyList(),
    val currentInternalPath: String = "",
    val selectedEntryPaths: Set<String> = emptySet(),
    val password: String? = null,
    val isLoading: Boolean = false
) {
    val visibleEntries: List<ArchiveEntryItem>
        get() = allEntries.filter { it.parentPath == currentInternalPath }
            .sortedWith(
                compareByDescending<ArchiveEntryItem> { it.isDirectory }
                    .thenBy { it.name.lowercase() }
            )

    val canNavigateUpInside: Boolean get() = currentInternalPath.isNotEmpty()
    val canMutateZip: Boolean get() = format == ArchiveFormat.ZIP
}

sealed interface FileViewerState {
    data class TextViewer(
        val title: String,
        val subtitle: String,
        val file: File?,
        val content: String,
        val isTruncated: Boolean,
        val isEditable: Boolean,
        val isDirty: Boolean = false
    ) : FileViewerState

    data class ImageViewer(
        val title: String,
        val subtitle: String,
        val file: File
    ) : FileViewerState

    data class HexViewer(
        val title: String,
        val subtitle: String,
        val lines: List<String>,
        val totalBytes: Long
    ) : FileViewerState

    data class PdfViewer(
        val title: String,
        val subtitle: String,
        val file: File
    ) : FileViewerState

    data class AudioViewer(
        val title: String,
        val subtitle: String,
        val file: File
    ) : FileViewerState

    data class VideoViewer(
        val title: String,
        val subtitle: String,
        val file: File
    ) : FileViewerState
}

data class PasswordPromptRequest(
    val archiveFile: File,
    val title: String,
    val errorMessage: String? = null,
    val onSubmit: (String) -> Unit
)

data class PropertiesSheetState(
    val item: FileItem,
    val computedFolderSize: Long? = null,
    val hashes: FileHashes? = null,
    val isComputingHashes: Boolean = false,
    val hashError: String? = null
)

data class FerroxUiState(
    val activeTab: FerroxTab = FerroxTab.FILES,
    val preferences: UserPreferences = UserPreferences(),
    val hasAllFilesAccess: Boolean = false,
    val quickRoots: List<QuickStorageRoot> = emptyList(),
    // Multi-Tab & Split-Pane Workspace
    val browserTabs: List<BrowserTab> = emptyList(),
    val activeBrowserTabId: String = "",
    val secondaryPaneTabId: String? = null,
    val isSplitPane: Boolean = false,
    val focusedPane: Int = 0, // 0 = Primary pane, 1 = Secondary pane
    // Clipboard & Archives
    val clipboard: ClipboardState = ClipboardState(),
    val archiveBrowser: ArchiveBrowserState? = null,
    val discoveredArchives: List<FileItem> = emptyList(),
    val isScanningArchives: Boolean = false,
    // Storage, Cleaner, Trash, APK Inspector, LAN Transfer
    val storageSummary: StorageSummary? = null,
    val isAnalyzingStorage: Boolean = false,
    val trashItems: List<TrashItem> = emptyList(),
    val isTrashOpen: Boolean = false,
    val cleanerResult: CleanerScanResult? = null,
    val isScanningCleaner: Boolean = false,
    val isCleanerOpen: Boolean = false,
    val apkInspection: ApkInspectionInfo? = null,
    val isInspectingApk: Boolean = false,
    val lanServerState: LanServerState = LanServerState(),
    val isLanTransferOpen: Boolean = false,
    // Concurrent background task queue
    val activeTasks: List<BackgroundTask> = emptyList(),
    // Modals & viewers
    val propertiesSheet: PropertiesSheetState? = null,
    val activeViewer: FileViewerState? = null,
    val archiveTestResult: ArchiveTestResult? = null,
    val convertArchiveTarget: FileItem? = null,
    val passwordPrompt: PasswordPromptRequest? = null,
    val snackbarMessage: String? = null
) {
    val primaryTab: BrowserTab
        get() = browserTabs.firstOrNull { it.id == activeBrowserTabId }
            ?: browserTabs.firstOrNull()
            ?: BrowserTab(id = "default", currentDirPath = "")

    val secondaryTab: BrowserTab?
        get() = if (isSplitPane) {
            browserTabs.firstOrNull { it.id == secondaryPaneTabId }
                ?: browserTabs.firstOrNull { it.id != primaryTab.id }
        } else null

    val focusedTab: BrowserTab
        get() = if (isSplitPane && focusedPane == 1 && secondaryTab != null) secondaryTab!! else primaryTab

    val oppositeTab: BrowserTab?
        get() = if (!isSplitPane) null else if (focusedPane == 1) primaryTab else secondaryTab

    val currentDirPath: String get() = focusedTab.currentDirPath
    val currentDir: File get() = focusedTab.currentDir
    val files: List<FileItem> get() = focusedTab.files
    val isLoadingFiles: Boolean get() = focusedTab.isLoadingFiles
    val isSearchActive: Boolean get() = focusedTab.isSearchActive
    val searchQuery: String get() = focusedTab.searchQuery
    val searchCategoryFilter: FileCategory? get() = focusedTab.searchCategoryFilter
    val searchResults: List<FileItem> get() = focusedTab.searchResults
    val isSearching: Boolean get() = focusedTab.isSearching
    val selectedPaths: Set<String> get() = focusedTab.selectedPaths
    val isSelectionMode: Boolean get() = focusedTab.isSelectionMode
    val isCurrentDirBookmarked: Boolean get() = currentDirPath in preferences.bookmarks
}
