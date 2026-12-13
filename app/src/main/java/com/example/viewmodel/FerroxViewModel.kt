package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FerroxPreferences
import com.example.engine.ApkInspector
import com.example.engine.ArchiveEngine
import com.example.engine.ArchivePasswordRequiredException
import com.example.engine.CleanerEngine
import com.example.engine.FileSystemEngine
import com.example.engine.FileThumbnailEngine
import com.example.engine.LanFileServer
import com.example.engine.TrashManager
import com.example.model.AccentPalette
import com.example.model.ArchiveEntryItem
import com.example.model.ArchiveFormat
import com.example.model.BackgroundTask
import com.example.model.BrowserTab
import com.example.model.ClipboardState
import com.example.model.CreateArchiveConfig
import com.example.model.DuplicateGroup
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.RowDensity
import com.example.model.SortField
import com.example.model.SortOrder
import com.example.model.ThemeMode
import com.example.model.TrashItem
import com.example.model.ViewMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class FerroxViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = FerroxPreferences(appContext)
    private val lanServer = LanFileServer(onFilesChanged = { refreshAllOpenTabs() })

    private val _uiState = MutableStateFlow(FerroxUiState())
    val uiState: StateFlow<FerroxUiState> = _uiState.asStateFlow()

    private val taskJobs = ConcurrentHashMap<String, Job>()
    private val searchJobs = ConcurrentHashMap<String, Job>()
    private val refreshJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    private var cachedWorkspaceCanonical: String? = null
    @Volatile
    private var cachedInternalCanonical: String? = null

    private data class ListingPrefsKey(
        val showHidden: Boolean,
        val sortField: SortField,
        val sortOrder: SortOrder,
        val foldersFirst: Boolean
    )

    init {
        val hasAccess = FileSystemEngine.hasAllFilesAccess()
        val workspace = FileSystemEngine.getAppWorkspaceDir(appContext)
        val initialDir = if (hasAccess && FileSystemEngine.getInternalStorageDir().canRead()) {
            FileSystemEngine.getInternalStorageDir()
        } else {
            workspace
        }
        val firstTabId = newTabId()
        val firstTab = BrowserTab(
            id = firstTabId,
            currentDirPath = initialDir.absolutePath,
            isLoadingFiles = true
        )
        _uiState.update {
            it.copy(
                hasAllFilesAccess = hasAccess,
                quickRoots = FileSystemEngine.getQuickStorageRoots(appContext),
                browserTabs = listOf(firstTab),
                activeBrowserTabId = firstTabId
            )
        }

        viewModelScope.launch {
            var lastListingKey: ListingPrefsKey? = null
            prefs.preferencesFlow.collect { userPrefs ->
                _uiState.update { it.copy(preferences = userPrefs) }
                val nextKey = ListingPrefsKey(
                    showHidden = userPrefs.showHiddenFiles,
                    sortField = userPrefs.sortField,
                    sortOrder = userPrefs.sortOrder,
                    foldersFirst = userPrefs.foldersFirst
                )
                if (lastListingKey != nextKey) {
                    lastListingKey = nextKey
                    refreshAllOpenTabs()
                }
            }
        }
        viewModelScope.launch {
            lanServer.state.collect { srvState ->
                _uiState.update { it.copy(lanServerState = srvState) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        lanServer.shutdown()
        taskJobs.values.forEach { it.cancel() }
        taskJobs.clear()
        searchJobs.values.forEach { it.cancel() }
        searchJobs.clear()
        refreshJobs.values.forEach { it.cancel() }
        refreshJobs.clear()
    }

    private fun newTabId(): String = "tab_${UUID.randomUUID().toString().take(8)}"

    fun onPermissionStatusRefreshed() {
        val hasAccess = FileSystemEngine.hasAllFilesAccess()
        val previouslyHad = _uiState.value.hasAllFilesAccess
        if (hasAccess == previouslyHad) return
        _uiState.update {
            it.copy(
                hasAllFilesAccess = hasAccess,
                quickRoots = FileSystemEngine.getQuickStorageRoots(appContext)
            )
        }
        if (hasAccess) {
            navigateTo(FileSystemEngine.getInternalStorageDir().absolutePath)
        } else {
            refreshAllOpenTabs()
        }
    }

    fun selectTab(tab: FerroxTab) {
        _uiState.update { it.copy(activeTab = tab) }
        when (tab) {
            FerroxTab.ARCHIVES -> {
                if (_uiState.value.discoveredArchives.isEmpty() && !_uiState.value.isScanningArchives) {
                    refreshArchivesHub()
                }
            }
            FerroxTab.STORAGE -> {
                if (_uiState.value.storageSummary == null && !_uiState.value.isAnalyzingStorage) {
                    refreshStorageSummary()
                }
                refreshTrash()
            }
            else -> Unit
        }
    }

    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }
    fun showMessage(message: String) = _uiState.update { it.copy(snackbarMessage = message) }

    // --- Multi-Tab & Split-Pane Management ---

    fun openNewBrowserTab(initialPath: String? = null, focusNewTab: Boolean = true): String {
        val state = _uiState.value
        val targetPath = initialPath
            ?.takeIf { File(it).exists() && File(it).isDirectory }
            ?: state.focusedTab.currentDirPath.ifBlank { FileSystemEngine.getAppWorkspaceDir(appContext).absolutePath }

        if (state.browserTabs.size >= 6) {
            showMessage("Maximum 6 workspace tabs open")
            return state.activeBrowserTabId
        }
        val id = newTabId()
        val tab = BrowserTab(id = id, currentDirPath = targetPath)
        _uiState.update { current ->
            current.copy(
                browserTabs = current.browserTabs + tab,
                activeBrowserTabId = if (focusNewTab) id else current.activeBrowserTabId,
                focusedPane = if (focusNewTab) 0 else current.focusedPane,
                activeTab = FerroxTab.FILES
            )
        }
        refreshTab(id)
        return id
    }

    fun selectBrowserTab(tabId: String) {
        _uiState.update { state ->
            if (state.browserTabs.none { it.id == tabId }) return@update state
            if (state.isSplitPane && state.focusedPane == 1) {
                if (tabId == state.activeBrowserTabId) {
                    // Swap panes cleanly
                    state.copy(
                        activeBrowserTabId = state.secondaryPaneTabId ?: state.activeBrowserTabId,
                        secondaryPaneTabId = tabId
                    )
                } else {
                    state.copy(secondaryPaneTabId = tabId)
                }
            } else {
                if (state.isSplitPane && tabId == state.secondaryPaneTabId) {
                    state.copy(
                        activeBrowserTabId = tabId,
                        secondaryPaneTabId = state.activeBrowserTabId
                    )
                } else {
                    state.copy(activeBrowserTabId = tabId, focusedPane = 0)
                }
            }
        }
        val tab = _uiState.value.browserTabs.firstOrNull { it.id == tabId }
        if (tab != null && tab.files.isEmpty()) {
            refreshTab(tabId)
        }
    }

    fun closeBrowserTab(tabId: String) {
        _uiState.update { state ->
            if (state.browserTabs.size <= 1) return@update state
            val remaining = state.browserTabs.filterNot { it.id == tabId }
            val nextActive = if (state.activeBrowserTabId == tabId) remaining.first().id else state.activeBrowserTabId
            val nextSecondary = when {
                !state.isSplitPane -> null
                remaining.size < 2 -> null
                state.secondaryPaneTabId == tabId -> remaining.firstOrNull { it.id != nextActive }?.id
                else -> state.secondaryPaneTabId
            }
            state.copy(
                browserTabs = remaining,
                activeBrowserTabId = nextActive,
                secondaryPaneTabId = nextSecondary,
                isSplitPane = state.isSplitPane && nextSecondary != null,
                focusedPane = if (nextSecondary == null) 0 else state.focusedPane
            )
        }
    }

    fun toggleSplitPane() {
        val state = _uiState.value
        if (state.isSplitPane) {
            _uiState.update { it.copy(isSplitPane = false, secondaryPaneTabId = null, focusedPane = 0) }
            return
        }
        val otherExisting = state.browserTabs.firstOrNull { it.id != state.activeBrowserTabId }
        val secondId = otherExisting?.id ?: run {
            val secondDir = FileSystemEngine.getAppWorkspaceDir(appContext).let { ws ->
                if (ws.absolutePath != state.primaryTab.currentDirPath) ws.absolutePath
                else state.primaryTab.currentDirPath
            }
            val newId = newTabId()
            val newTab = BrowserTab(id = newId, currentDirPath = secondDir)
            _uiState.update { it.copy(browserTabs = it.browserTabs + newTab) }
            newId
        }
        _uiState.update {
            it.copy(
                isSplitPane = true,
                secondaryPaneTabId = secondId,
                focusedPane = 0,
                activeTab = FerroxTab.FILES
            )
        }
        refreshTab(secondId)
    }

    fun setFocusedPane(paneIndex: Int) {
        if (!_uiState.value.isSplitPane) return
        _uiState.update { it.copy(focusedPane = paneIndex.coerceIn(0, 1)) }
    }

    private fun updateTabState(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        _uiState.update { state ->
            state.copy(
                browserTabs = state.browserTabs.map { tab ->
                    if (tab.id == tabId) transform(tab) else tab
                }
            )
        }
    }

    // --- Navigation ---

    fun navigateTo(path: String, tabId: String = _uiState.value.focusedTab.id) {
        val previousPath = _uiState.value.browserTabs.firstOrNull { it.id == tabId }?.currentDirPath
        updateTabState(tabId) {
            it.copy(
                currentDirPath = path,
                selectedPaths = emptySet(),
                isSelectionMode = false,
                isSearchActive = false,
                searchQuery = "",
                searchCategoryFilter = null
            )
        }
        _uiState.update { it.copy(activeTab = FerroxTab.FILES) }
        refreshTab(tabId, fallbackPath = previousPath)
    }

    fun canNavigateUp(tabId: String = _uiState.value.focusedTab.id): Boolean {
        return _uiState.value.browserTabs.firstOrNull { it.id == tabId }?.canNavigateUp ?: false
    }

    private fun computeCanNavigateUpIo(dir: File): Boolean {
        val workspaceRoot = cachedWorkspaceCanonical ?: runCatching {
            FileSystemEngine.getAppWorkspaceDir(appContext).canonicalPath
        }.getOrDefault("").also { cachedWorkspaceCanonical = it }
        val internalRoot = cachedInternalCanonical ?: runCatching {
            FileSystemEngine.getInternalStorageDir().canonicalPath
        }.getOrDefault("").also { cachedInternalCanonical = it }
        val canonicalCurrent = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
        if (canonicalCurrent == workspaceRoot || canonicalCurrent == internalRoot || canonicalCurrent == "/") {
            return false
        }
        val parent = dir.parentFile ?: return false
        return parent.canRead()
    }

    fun navigateUp(tabId: String = _uiState.value.focusedTab.id): Boolean {
        val tab = _uiState.value.browserTabs.firstOrNull { it.id == tabId } ?: return false
        if (!tab.canNavigateUp) return false
        val parent = File(tab.currentDirPath).parentFile ?: return false
        navigateTo(parent.absolutePath, tabId)
        return true
    }

    fun refreshTab(tabId: String, fallbackPath: String? = null) {
        val state = _uiState.value
        val tab = state.browserTabs.firstOrNull { it.id == tabId } ?: return
        val dirPath = tab.currentDirPath
        val showLoadingSpinner = tab.files.isEmpty()

        refreshJobs[tabId]?.cancel()
        refreshJobs[tabId] = viewModelScope.launch {
            if (showLoadingSpinner) {
                updateTabState(tabId) { it.copy(isLoadingFiles = true) }
            }
            val dir = File(dirPath)
            val prefsSnapshot = _uiState.value.preferences
            val result = withContext(Dispatchers.IO) {
                if (!dir.exists() || !dir.isDirectory) {
                    null
                } else {
                    val items = runCatching {
                        FileSystemEngine.listDirectory(
                            dir = dir,
                            showHidden = prefsSnapshot.showHiddenFiles,
                            sortField = prefsSnapshot.sortField,
                            sortOrder = prefsSnapshot.sortOrder,
                            foldersFirst = prefsSnapshot.foldersFirst
                        )
                    }.getOrDefault(emptyList())
                    val canUp = computeCanNavigateUpIo(dir)
                    items to canUp
                }
            }
            if (result == null) {
                if (fallbackPath != null && fallbackPath != dirPath) {
                    updateTabState(tabId) { it.copy(currentDirPath = fallbackPath, isLoadingFiles = false) }
                } else {
                    updateTabState(tabId) { it.copy(isLoadingFiles = false) }
                }
                showMessage("Folder is not accessible: ${dir.name}")
            } else {
                val (items, canUp) = result
                updateTabState(tabId) {
                    if (it.currentDirPath == dirPath) {
                        it.copy(files = items, isLoadingFiles = false, canNavigateUp = canUp)
                    } else it
                }
                val thumbPx = if (_uiState.value.preferences.viewMode == ViewMode.GRID) {
                    FileThumbnailEngine.GRID_THUMB_PX
                } else {
                    FileThumbnailEngine.LIST_THUMB_PX
                }
                FileThumbnailEngine.prefetchFirstItems(appContext, items, targetPx = thumbPx)
            }
        }
    }

    fun refreshCurrentDirectory() = refreshTab(_uiState.value.focusedTab.id)

    fun refreshAllOpenTabs() {
        _uiState.value.browserTabs.forEach { refreshTab(it.id) }
    }

    // --- Selection & Multi-Select ---

    fun toggleSelectionMode(forceValue: Boolean? = null, tabId: String = _uiState.value.focusedTab.id) {
        updateTabState(tabId) { tab ->
            val next = forceValue ?: !tab.isSelectionMode
            tab.copy(
                isSelectionMode = next,
                selectedPaths = if (next) tab.selectedPaths else emptySet()
            )
        }
    }

    fun toggleItemSelection(path: String, tabId: String = _uiState.value.focusedTab.id) {
        updateTabState(tabId) { tab ->
            val updated = tab.selectedPaths.toMutableSet()
            if (!updated.add(path)) updated.remove(path)
            tab.copy(selectedPaths = updated, isSelectionMode = updated.isNotEmpty())
        }
    }

    fun selectAllVisible(tabId: String = _uiState.value.focusedTab.id) {
        updateTabState(tabId) { tab ->
            val visible = if (tab.isSearchActive) tab.searchResults else tab.files
            tab.copy(
                selectedPaths = visible.map { it.path }.toSet(),
                isSelectionMode = visible.isNotEmpty()
            )
        }
    }

    fun invertSelection(tabId: String = _uiState.value.focusedTab.id) {
        updateTabState(tabId) { tab ->
            val visible = if (tab.isSearchActive) tab.searchResults else tab.files
            val inverted = visible.map { it.path }.toSet() - tab.selectedPaths
            tab.copy(selectedPaths = inverted, isSelectionMode = inverted.isNotEmpty())
        }
    }

    fun clearSelection(tabId: String = _uiState.value.focusedTab.id) {
        updateTabState(tabId) { it.copy(selectedPaths = emptySet(), isSelectionMode = false) }
    }

    // --- Search ---

    fun setSearchActive(active: Boolean, tabId: String = _uiState.value.focusedTab.id) {
        updateTabState(tabId) {
            it.copy(
                isSearchActive = active,
                searchQuery = if (active) it.searchQuery else "",
                searchCategoryFilter = if (active) it.searchCategoryFilter else null,
                searchResults = if (active) it.searchResults else emptyList()
            )
        }
        if (active) runSearch(tabId)
    }

    fun updateSearchQuery(query: String, tabId: String = _uiState.value.focusedTab.id) {
        updateTabState(tabId) { it.copy(searchQuery = query) }
        runSearch(tabId)
    }

    fun updateSearchCategory(category: FileCategory?, tabId: String = _uiState.value.focusedTab.id) {
        updateTabState(tabId) { it.copy(searchCategoryFilter = category) }
        runSearch(tabId)
    }

    private fun runSearch(tabId: String) {
        searchJobs[tabId]?.cancel()
        val tab = _uiState.value.browserTabs.firstOrNull { it.id == tabId } ?: return
        if (!tab.isSearchActive) return
        searchJobs[tabId] = viewModelScope.launch {
            updateTabState(tabId) { it.copy(isSearching = true) }
            val results = FileSystemEngine.searchRecursive(
                rootDir = tab.currentDir,
                query = tab.searchQuery,
                categoryFilter = tab.searchCategoryFilter,
                showHidden = _uiState.value.preferences.showHiddenFiles
            )
            updateTabState(tabId) { it.copy(searchResults = results, isSearching = false) }
        }
    }

    // --- File Operations ---

    fun createFolder(name: String) {
        val targetDir = _uiState.value.focusedTab.currentDir
        viewModelScope.launch {
            runCatching { FileSystemEngine.createFolder(targetDir, name) }
                .onSuccess {
                    refreshAllOpenTabs()
                    showMessage("Folder '${it.name}' created")
                }
                .onFailure { showMessage(it.message ?: "Could not create folder") }
        }
    }

    fun createFile(name: String, initialContent: String = "") {
        val targetDir = _uiState.value.focusedTab.currentDir
        viewModelScope.launch {
            runCatching { FileSystemEngine.createTextFile(targetDir, name, initialContent) }
                .onSuccess { created ->
                    refreshAllOpenTabs()
                    showMessage("File '${created.name}' created")
                    openTextViewer(created)
                }
                .onFailure { showMessage(it.message ?: "Could not create file") }
        }
    }

    fun importUri(uri: Uri) {
        val destDir = _uiState.value.focusedTab.currentDir
        launchTask("Importing file", indeterminate = true) { _ ->
            val imported = FileSystemEngine.importDocumentUri(appContext, uri, destDir)
            refreshAllOpenTabs()
            refreshArchivesHub()
            showMessage("Imported '${imported.name}'")
        }
    }

    fun openExternalArchiveUri(uri: Uri) {
        launchTask("Opening external file", indeterminate = true) { _ ->
            val cached = FileSystemEngine.copyContentUriToCache(appContext, uri)
            when {
                ArchiveFormat.detect(cached.name) != null -> openArchiveBrowser(cached)
                FileSystemEngine.isPdfPreviewable(cached.name) -> openPdfViewer(cached)
                FileSystemEngine.isImagePreviewable(cached.name) -> openImageViewer(cached)
                FileSystemEngine.isAudioPreviewable(cached.name) -> openAudioViewer(cached)
                FileSystemEngine.isVideoPreviewable(cached.name) -> openVideoViewer(cached)
                FileSystemEngine.isTextPreviewable(cached.name) -> openTextViewer(cached)
                else -> openHexViewer(cached)
            }
        }
    }

    fun renameFile(item: FileItem, newName: String) {
        viewModelScope.launch {
            runCatching { FileSystemEngine.renameItem(item.file, newName) }
                .onSuccess {
                    refreshAllOpenTabs()
                    refreshArchivesHub()
                    showMessage("Renamed to '${it.name}'")
                }
                .onFailure { showMessage(it.message ?: "Rename failed") }
        }
    }

    fun batchRenameSelected(prefix: String) {
        val tabId = _uiState.value.focusedTab.id
        val files = _uiState.value.focusedTab.selectedPaths.map { File(it) }.filter { it.exists() }
        if (files.isEmpty()) return
        launchTask("Batch renaming ${files.size} items", indeterminate = true) { _ ->
            val count = FileSystemEngine.batchRename(files, prefix)
            clearSelection(tabId)
            refreshAllOpenTabs()
            showMessage("Renamed $count item(s) with prefix '$prefix'")
        }
    }

    fun copyToClipboard(paths: List<String>, isCut: Boolean, tabId: String = _uiState.value.focusedTab.id) {
        if (paths.isEmpty()) return
        clearSelection(tabId)
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(sourcePaths = paths, isCut = isCut),
                snackbarMessage = if (isCut) "${paths.size} item(s) cut — navigate and Paste"
                else "${paths.size} item(s) copied — navigate and Paste"
            )
        }
    }

    fun clearClipboard() = _uiState.update { it.copy(clipboard = ClipboardState()) }

    fun pasteClipboardHere(targetTabId: String = _uiState.value.focusedTab.id) {
        val clip = _uiState.value.clipboard
        if (clip.isEmpty) return
        val destDir = _uiState.value.browserTabs.firstOrNull { it.id == targetTabId }?.currentDir
            ?: _uiState.value.focusedTab.currentDir
        val sources = clip.sourcePaths.map { File(it) }
        launchTask(if (clip.isCut) "Moving to ${destDir.name}" else "Copying to ${destDir.name}") { onProg ->
            FileSystemEngine.copyOrMoveItems(
                sources = sources,
                destDir = destDir,
                isMove = clip.isCut,
                onProgress = onProg
            )
            if (clip.isCut) clearClipboard()
            refreshAllOpenTabs()
            refreshArchivesHub()
            showMessage("${if (clip.isCut) "Moved" else "Copied"} ${sources.size} item(s)")
        }
    }

    fun transferToOtherPane(paths: List<String>, isMove: Boolean) {
        val destTab = _uiState.value.oppositeTab ?: run {
            showMessage("Enable Split-Pane mode to send directly to the other pane")
            return
        }
        val sourceTabId = _uiState.value.focusedTab.id
        val sources = paths.map { File(it) }.filter { it.exists() }
        if (sources.isEmpty()) return
        val destDir = destTab.currentDir
        launchTask("${if (isMove) "Moving" else "Copying"} -> ${destTab.title}") { onProg ->
            FileSystemEngine.copyOrMoveItems(
                sources = sources,
                destDir = destDir,
                isMove = isMove,
                onProgress = onProg
            )
            clearSelection(sourceTabId)
            refreshAllOpenTabs()
            refreshArchivesHub()
            showMessage("${if (isMove) "Moved" else "Copied"} ${sources.size} item(s) to '${destTab.title}'")
        }
    }

    fun deletePaths(paths: List<String>, forcePermanent: Boolean = false) {
        if (paths.isEmpty()) return
        val tabId = _uiState.value.focusedTab.id
        val files = paths.map { File(it) }
        val useTrash = _uiState.value.preferences.useTrashBin && !forcePermanent
        if (useTrash) {
            launchTask("Moving to Recycle Bin") { onProg ->
                val moved = TrashManager.moveToTrash(appContext, files, onProg)
                clearSelection(tabId)
                refreshAllOpenTabs()
                refreshArchivesHub()
                refreshTrash()
                showMessage("Moved $moved item(s) to Recycle Bin")
            }
        } else {
            launchTask("Deleting permanently") { onProg ->
                FileSystemEngine.deleteItems(files, onProg)
                clearSelection(tabId)
                refreshAllOpenTabs()
                refreshArchivesHub()
                showMessage("Permanently deleted ${files.size} item(s)")
            }
        }
    }

    // --- Archive Operations (Create, Extract, Batch Extract, Convert, Test) ---

    fun compressFiles(sourcePaths: List<String>, config: CreateArchiveConfig) {
        val tabId = _uiState.value.focusedTab.id
        val sources = sourcePaths.map { File(it) }.filter { it.exists() }
        if (sources.isEmpty()) {
            showMessage("No files selected to compress.")
            return
        }
        val destDir = _uiState.value.focusedTab.currentDir
        launchTask("Compressing ${config.format.label}") { onProg ->
            val outFile = ArchiveEngine.createArchive(
                sources = sources,
                destinationDir = destDir,
                config = config,
                onProgress = onProg
            )
            clearSelection(tabId)
            refreshAllOpenTabs()
            refreshArchivesHub()
            showMessage("Created '${outFile.name}' (${FileSystemEngine.formatBytes(outFile.length())})")
        }
    }

    fun extractArchiveHere(archiveFile: File, password: String? = null) {
        val destDir = archiveFile.parentFile ?: _uiState.value.focusedTab.currentDir
        performExtract(archiveFile, destDir, password, selectedEntries = null)
    }

    fun extractArchiveToSubfolder(archiveFile: File, password: String? = null) {
        val parent = archiveFile.parentFile ?: _uiState.value.focusedTab.currentDir
        val folderName = stripArchiveExtension(archiveFile.name)
        val destDir = FileSystemEngine.resolveUniqueFile(parent, folderName)
        performExtract(archiveFile, destDir, password, selectedEntries = null)
    }

    fun extractArchiveToOtherPane(archiveFile: File, password: String? = null) {
        val destTab = _uiState.value.oppositeTab ?: run {
            extractArchiveToSubfolder(archiveFile, password)
            return
        }
        val destDir = FileSystemEngine.resolveUniqueFile(destTab.currentDir, stripArchiveExtension(archiveFile.name))
        performExtract(archiveFile, destDir, password, selectedEntries = null)
    }

    fun extractArchiveToCustomDir(
        archiveFile: File,
        destDir: File,
        password: String? = null,
        selectedEntries: Set<String>? = null
    ) {
        performExtract(archiveFile, destDir, password, selectedEntries)
    }

    fun batchExtractArchives(paths: List<String>) {
        val archives = paths.map { File(it) }.filter { it.isFile && ArchiveFormat.detect(it.name) != null }
        if (archives.isEmpty()) {
            showMessage("No supported archives selected.")
            return
        }
        val tabId = _uiState.value.focusedTab.id
        launchTask("Batch extracting ${archives.size} archives") { onProg ->
            var succeeded = 0
            archives.forEachIndexed { idx, archive ->
                onProg(archive.name, idx + 1, archives.size)
                val parent = archive.parentFile ?: _uiState.value.focusedTab.currentDir
                val destDir = FileSystemEngine.resolveUniqueFile(parent, stripArchiveExtension(archive.name))
                runCatching {
                    ArchiveEngine.extractArchive(archiveFile = archive, destDir = destDir)
                }.onSuccess { succeeded++ }
            }
            clearSelection(tabId)
            refreshAllOpenTabs()
            showMessage("Batch extracted $succeeded of ${archives.size} archive(s)")
        }
    }

    fun openConvertArchiveDialog(item: FileItem) {
        _uiState.update { it.copy(convertArchiveTarget = item) }
    }

    fun dismissConvertArchiveDialog() {
        _uiState.update { it.copy(convertArchiveTarget = null) }
    }

    fun convertArchive(sourceArchive: File, targetConfig: CreateArchiveConfig, sourcePassword: String? = null) {
        val destDir = sourceArchive.parentFile ?: _uiState.value.focusedTab.currentDir
        dismissConvertArchiveDialog()
        launchTask("Converting -> ${targetConfig.format.label}") { onProg ->
            try {
                val outFile = ArchiveEngine.convertArchive(
                    sourceArchive = sourceArchive,
                    destDir = destDir,
                    targetConfig = targetConfig,
                    sourcePassword = sourcePassword,
                    onProgress = onProg
                )
                refreshAllOpenTabs()
                refreshArchivesHub()
                showMessage("Converted to '${outFile.name}' (${FileSystemEngine.formatBytes(outFile.length())})")
            } catch (e: ArchivePasswordRequiredException) {
                _uiState.update {
                    it.copy(
                        passwordPrompt = PasswordPromptRequest(
                            archiveFile = sourceArchive,
                            title = "Source password for ${sourceArchive.name}",
                            errorMessage = e.message,
                            onSubmit = { enteredPwd ->
                                dismissPasswordPrompt()
                                convertArchive(sourceArchive, targetConfig, enteredPwd)
                            }
                        )
                    )
                }
            }
        }
    }

    private fun stripArchiveExtension(fileName: String): String {
        val lower = fileName.lowercase()
        val compoundSuffixes = listOf(".tar.gz", ".tar.zst", ".tar.bz2", ".tar.xz", ".tgz", ".tzst", ".tbz2", ".txz")
        for (s in compoundSuffixes) {
            if (lower.endsWith(s)) {
                return fileName.dropLast(s.length).ifBlank { "${fileName}_extracted" }
            }
        }
        return fileName.substringBeforeLast('.').ifBlank { "${fileName}_extracted" }
    }

    private fun performExtract(
        archiveFile: File,
        destDir: File,
        password: String?,
        selectedEntries: Set<String>?
    ) {
        launchTask("Extracting ${archiveFile.name}") { onProg ->
            try {
                val count = ArchiveEngine.extractArchive(
                    archiveFile = archiveFile,
                    destDir = destDir,
                    password = password,
                    selectedEntryPaths = selectedEntries,
                    onProgress = onProg
                )
                refreshAllOpenTabs()
                showMessage("Extracted $count item(s) to '${destDir.name}'")
            } catch (e: ArchivePasswordRequiredException) {
                _uiState.update {
                    it.copy(
                        passwordPrompt = PasswordPromptRequest(
                            archiveFile = archiveFile,
                            title = "Password for ${archiveFile.name}",
                            errorMessage = e.message,
                            onSubmit = { enteredPwd ->
                                dismissPasswordPrompt()
                                performExtract(archiveFile, destDir, enteredPwd, selectedEntries)
                            }
                        )
                    )
                }
            }
        }
    }

    fun testArchiveIntegrity(archiveFile: File, password: String? = null) {
        launchTask("Testing ${archiveFile.name}", indeterminate = true) { _ ->
            try {
                val result = ArchiveEngine.testArchive(archiveFile, password)
                _uiState.update { it.copy(archiveTestResult = result) }
            } catch (e: ArchivePasswordRequiredException) {
                _uiState.update {
                    it.copy(
                        passwordPrompt = PasswordPromptRequest(
                            archiveFile = archiveFile,
                            title = "Password to test ${archiveFile.name}",
                            errorMessage = e.message,
                            onSubmit = { enteredPwd ->
                                dismissPasswordPrompt()
                                testArchiveIntegrity(archiveFile, enteredPwd)
                            }
                        )
                    )
                }
            }
        }
    }

    fun dismissArchiveTestResult() = _uiState.update { it.copy(archiveTestResult = null) }
    fun dismissPasswordPrompt() = _uiState.update { it.copy(passwordPrompt = null) }

    // --- In-Archive Virtual Browser ---

    fun openArchiveBrowser(archiveFile: File, password: String? = null) {
        val format = ArchiveFormat.detect(archiveFile.name) ?: run {
            showMessage("Unsupported archive format.")
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    archiveBrowser = ArchiveBrowserState(
                        archiveFile = archiveFile,
                        format = format,
                        password = password,
                        isLoading = true
                    )
                )
            }
            runCatching { ArchiveEngine.listEntries(archiveFile, password) }
                .onSuccess { entries ->
                    _uiState.update { state ->
                        state.copy(
                            archiveBrowser = state.archiveBrowser?.copy(
                                allEntries = entries,
                                isLoading = false
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(archiveBrowser = null) }
                    if (err is ArchivePasswordRequiredException) {
                        _uiState.update {
                            it.copy(
                                passwordPrompt = PasswordPromptRequest(
                                    archiveFile = archiveFile,
                                    title = "Password for ${archiveFile.name}",
                                    errorMessage = err.message,
                                    onSubmit = { enteredPwd ->
                                        dismissPasswordPrompt()
                                        openArchiveBrowser(archiveFile, enteredPwd)
                                    }
                                )
                            )
                        }
                    } else {
                        showMessage("Failed to open archive: ${err.message ?: "Corrupt archive"}")
                    }
                }
        }
    }

    fun closeArchiveBrowser() = _uiState.update { it.copy(archiveBrowser = null) }

    fun navigateInsideArchive(internalPath: String) {
        _uiState.update { state ->
            state.copy(
                archiveBrowser = state.archiveBrowser?.copy(
                    currentInternalPath = internalPath,
                    selectedEntryPaths = emptySet()
                )
            )
        }
    }

    fun navigateUpInsideArchive(): Boolean {
        val browser = _uiState.value.archiveBrowser ?: return false
        if (!browser.canNavigateUpInside) return false
        navigateInsideArchive(browser.currentInternalPath.substringBeforeLast('/', ""))
        return true
    }

    fun toggleArchiveEntrySelection(entryPath: String) {
        _uiState.update { state ->
            val browser = state.archiveBrowser ?: return@update state
            val updated = browser.selectedEntryPaths.toMutableSet()
            if (!updated.add(entryPath)) updated.remove(entryPath)
            state.copy(archiveBrowser = browser.copy(selectedEntryPaths = updated))
        }
    }

    fun previewArchiveEntry(entry: ArchiveEntryItem, passwordOverride: String? = null) {
        val browser = _uiState.value.archiveBrowser ?: return
        val pwd = passwordOverride ?: browser.password
        launchTask("Reading ${entry.name}", indeterminate = true) { _ ->
            try {
                val bytes = ArchiveEngine.readEntryPreviewBytes(
                    archiveFile = browser.archiveFile,
                    entryPath = entry.entryPath,
                    password = pwd
                )
                if (FileSystemEngine.isTextPreviewable(entry.name)) {
                    _uiState.update {
                        it.copy(
                            activeViewer = FileViewerState.TextViewer(
                                title = entry.name,
                                subtitle = "Inside ${browser.archiveFile.name} · ${FileSystemEngine.formatBytes(entry.uncompressedSize)}",
                                file = null,
                                content = String(bytes, Charsets.UTF_8),
                                isTruncated = entry.uncompressedSize > bytes.size,
                                isEditable = false
                            )
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            activeViewer = FileViewerState.HexViewer(
                                title = entry.name,
                                subtitle = "Inside ${browser.archiveFile.name} · Hex Preview",
                                lines = FileSystemEngine.formatHexLines(bytes.copyOf(minOf(bytes.size, 8192))),
                                totalBytes = entry.uncompressedSize
                            )
                        )
                    }
                }
            } catch (e: ArchivePasswordRequiredException) {
                _uiState.update {
                    it.copy(
                        passwordPrompt = PasswordPromptRequest(
                            archiveFile = browser.archiveFile,
                            title = "Password for ${browser.archiveFile.name}",
                            errorMessage = e.message,
                            onSubmit = { enteredPwd ->
                                dismissPasswordPrompt()
                                _uiState.update { s ->
                                    s.copy(archiveBrowser = s.archiveBrowser?.copy(password = enteredPwd))
                                }
                                previewArchiveEntry(entry, enteredPwd)
                            }
                        )
                    )
                }
            }
        }
    }

    fun removeSelectedEntriesFromOpenZip() {
        val browser = _uiState.value.archiveBrowser ?: return
        if (!browser.canMutateZip || browser.selectedEntryPaths.isEmpty()) return
        val targets = browser.selectedEntryPaths
        launchTask("Updating ${browser.archiveFile.name}", indeterminate = true) { _ ->
            ArchiveEngine.removeEntriesFromZip(browser.archiveFile, targets, browser.password)
            openArchiveBrowser(browser.archiveFile, browser.password)
            refreshAllOpenTabs()
            showMessage("Removed ${targets.size} entry(s) from archive")
        }
    }

    fun extractSelectedEntriesFromOpenArchive() {
        val browser = _uiState.value.archiveBrowser ?: return
        val destDir = browser.archiveFile.parentFile ?: _uiState.value.focusedTab.currentDir
        val selected = browser.selectedEntryPaths.takeIf { it.isNotEmpty() }
        performExtract(browser.archiveFile, destDir, browser.password, selected)
    }

    fun addClipboardFilesToOpenZip() {
        val browser = _uiState.value.archiveBrowser ?: return
        val clip = _uiState.value.clipboard
        if (!browser.canMutateZip || clip.isEmpty) return
        val filesToAdd = clip.sourcePaths.map { File(it) }.filter { it.exists() }
        if (filesToAdd.isEmpty()) return
        launchTask("Adding ${filesToAdd.size} item(s) to ${browser.archiveFile.name}", indeterminate = true) { _ ->
            ArchiveEngine.addFilesToZip(
                archiveFile = browser.archiveFile,
                filesToAdd = filesToAdd,
                targetFolderInsideZip = browser.currentInternalPath,
                password = browser.password
            )
            if (clip.isCut) clearClipboard()
            openArchiveBrowser(browser.archiveFile, browser.password)
            refreshAllOpenTabs()
            showMessage("Added ${filesToAdd.size} item(s) to '${browser.archiveFile.name}'")
        }
    }

    // --- Built-in Viewers (Text, Image, Hex, PDF, Audio, Video) ---

    fun openTextViewer(file: File) {
        viewModelScope.launch {
            runCatching { FileSystemEngine.readTextPreview(file) }
                .onSuccess { (text, truncated) ->
                    _uiState.update {
                        it.copy(
                            activeViewer = FileViewerState.TextViewer(
                                title = file.name,
                                subtitle = "${FileSystemEngine.formatBytes(file.length())} · UTF-8",
                                file = file,
                                content = text,
                                isTruncated = truncated,
                                isEditable = file.canWrite() && !truncated
                            )
                        )
                    }
                }
                .onFailure { showMessage("Could not open text file: ${it.message}") }
        }
    }

    fun updateTextViewerContent(newContent: String) {
        _uiState.update { state ->
            val viewer = state.activeViewer as? FileViewerState.TextViewer ?: return@update state
            state.copy(activeViewer = viewer.copy(content = newContent, isDirty = true))
        }
    }

    fun saveTextViewerFile() {
        val viewer = _uiState.value.activeViewer as? FileViewerState.TextViewer ?: return
        val file = viewer.file ?: return
        viewModelScope.launch {
            runCatching { FileSystemEngine.saveTextFile(file, viewer.content) }
                .onSuccess {
                    _uiState.update { state ->
                        val current = state.activeViewer as? FileViewerState.TextViewer
                        state.copy(
                            activeViewer = current?.copy(
                                isDirty = false,
                                subtitle = "${FileSystemEngine.formatBytes(file.length())} · Saved"
                            )
                        )
                    }
                    refreshAllOpenTabs()
                    showMessage("Saved '${file.name}'")
                }
                .onFailure { showMessage("Save failed: ${it.message}") }
        }
    }

    fun openImageViewer(file: File) {
        _uiState.update {
            it.copy(
                activeViewer = FileViewerState.ImageViewer(
                    title = file.name,
                    subtitle = "${FileSystemEngine.formatBytes(file.length())} · ${file.extension.uppercase()}",
                    file = file
                )
            )
        }
    }

    fun openPdfViewer(file: File) {
        _uiState.update {
            it.copy(
                activeViewer = FileViewerState.PdfViewer(
                    title = file.name,
                    subtitle = "${FileSystemEngine.formatBytes(file.length())} · PDF Document",
                    file = file
                )
            )
        }
    }

    fun openAudioViewer(file: File) {
        _uiState.update {
            it.copy(
                activeViewer = FileViewerState.AudioViewer(
                    title = file.name,
                    subtitle = "${FileSystemEngine.formatBytes(file.length())} · ${file.extension.uppercase()} Audio",
                    file = file
                )
            )
        }
    }

    fun openVideoViewer(file: File) {
        _uiState.update {
            it.copy(
                activeViewer = FileViewerState.VideoViewer(
                    title = file.name,
                    subtitle = "${FileSystemEngine.formatBytes(file.length())} · ${file.extension.uppercase()} Video",
                    file = file
                )
            )
        }
    }

    fun openHexViewer(file: File) {
        viewModelScope.launch {
            runCatching { FileSystemEngine.readHexPreview(file) }
                .onSuccess { lines ->
                    _uiState.update {
                        it.copy(
                            activeViewer = FileViewerState.HexViewer(
                                title = file.name,
                                subtitle = "${FileSystemEngine.formatBytes(file.length())} · First 16 KB",
                                lines = lines,
                                totalBytes = file.length()
                            )
                        )
                    }
                }
                .onFailure { showMessage("Hex viewer failed: ${it.message}") }
        }
    }

    fun closeViewer() = _uiState.update { it.copy(activeViewer = null) }

    // --- Properties & Checksums ---

    fun openPropertiesSheet(item: FileItem) {
        _uiState.update { it.copy(propertiesSheet = PropertiesSheetState(item = item)) }
        viewModelScope.launch {
            val enriched = withContext(Dispatchers.IO) {
                FileSystemEngine.toFileItem(
                    file = item.file,
                    countChildren = item.isDirectory,
                    includePermissions = true
                )
            }
            val totalSize = if (item.isDirectory) FileSystemEngine.computeDirectorySize(item.file) else null
            _uiState.update { state ->
                if (state.propertiesSheet?.item?.path == item.path) {
                    state.copy(
                        propertiesSheet = state.propertiesSheet.copy(
                            item = enriched,
                            computedFolderSize = totalSize
                        )
                    )
                } else state
            }
        }
    }

    fun closePropertiesSheet() = _uiState.update { it.copy(propertiesSheet = null) }

    fun computeHashesForProperties() {
        val prop = _uiState.value.propertiesSheet ?: return
        if (prop.item.isDirectory || prop.isComputingHashes) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(propertiesSheet = prop.copy(isComputingHashes = true, hashError = null))
            }
            runCatching { FileSystemEngine.computeHashes(prop.item.file) }
                .onSuccess { hashes ->
                    _uiState.update { state ->
                        state.copy(
                            propertiesSheet = state.propertiesSheet?.copy(
                                hashes = hashes,
                                isComputingHashes = false
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { state ->
                        state.copy(
                            propertiesSheet = state.propertiesSheet?.copy(
                                isComputingHashes = false,
                                hashError = err.message ?: "Checksum calculation failed"
                            )
                        )
                    }
                }
        }
    }

    // --- APK Inspector ---

    fun inspectApk(apkFile: File) {
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingApk = true) }
            runCatching { ApkInspector.inspectApk(appContext, apkFile) }
                .onSuccess { info ->
                    _uiState.update { it.copy(apkInspection = info, isInspectingApk = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isInspectingApk = false) }
                    showMessage(err.message ?: "Could not inspect APK")
                }
        }
    }

    fun closeApkInspector() = _uiState.update { it.copy(apkInspection = null) }

    // --- Recycle Bin / Trash ---

    fun openTrashBin() {
        _uiState.update { it.copy(isTrashOpen = true) }
        refreshTrash()
    }

    fun closeTrashBin() = _uiState.update { it.copy(isTrashOpen = false) }

    fun refreshTrash() {
        viewModelScope.launch {
            val items = runCatching { TrashManager.listTrash(appContext) }.getOrDefault(emptyList())
            _uiState.update { it.copy(trashItems = items) }
        }
    }

    fun restoreTrashItem(item: TrashItem) {
        launchTask("Restoring ${item.originalName}", indeterminate = true) { _ ->
            val restored = TrashManager.restoreItem(appContext, item)
            refreshTrash()
            refreshAllOpenTabs()
            showMessage("Restored '${restored.name}'")
        }
    }

    fun deleteTrashItemPermanently(item: TrashItem) {
        viewModelScope.launch {
            TrashManager.deletePermanently(appContext, item)
            refreshTrash()
            showMessage("Permanently removed '${item.originalName}'")
        }
    }

    fun emptyTrash() {
        launchTask("Emptying Recycle Bin", indeterminate = true) { _ ->
            val count = TrashManager.emptyTrash(appContext)
            refreshTrash()
            showMessage("Emptied $count item(s) from Recycle Bin")
        }
    }

    // --- Duplicate & Empty Folder Cleaner ---

    fun openCleaner() {
        _uiState.update { it.copy(isCleanerOpen = true) }
        runCleanerScan()
    }

    fun closeCleaner() = _uiState.update { it.copy(isCleanerOpen = false) }

    fun runCleanerScan() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningCleaner = true) }
            val hasAccess = FileSystemEngine.hasAllFilesAccess()
            val rootDir = if (hasAccess) FileSystemEngine.getInternalStorageDir()
            else FileSystemEngine.getAppWorkspaceDir(appContext)
            val label = if (hasAccess) "Internal Storage" else "Ferrox Workspace"
            val result = runCatching {
                CleanerEngine.scanForDuplicatesAndEmptyFolders(rootDir, label)
            }.getOrNull()
            _uiState.update { it.copy(cleanerResult = result, isScanningCleaner = false) }
        }
    }

    fun cleanDuplicateGroup(group: DuplicateGroup) {
        val copiesToDelete = group.files.drop(1).map { it.file }
        if (copiesToDelete.isEmpty()) return
        launchTask("Cleaning duplicate copies") { onProg ->
            if (_uiState.value.preferences.useTrashBin) {
                TrashManager.moveToTrash(appContext, copiesToDelete, onProg)
            } else {
                FileSystemEngine.deleteItems(copiesToDelete, onProg)
            }
            refreshTrash()
            refreshAllOpenTabs()
            runCleanerScan()
            showMessage("Cleaned ${copiesToDelete.size} duplicate copy(s)")
        }
    }

    fun cleanAllEmptyFolders() {
        val empty = _uiState.value.cleanerResult?.emptyFolders ?: return
        if (empty.isEmpty()) return
        launchTask("Removing empty folders") { onProg ->
            FileSystemEngine.deleteItems(empty.map { it.file }, onProg)
            refreshAllOpenTabs()
            runCleanerScan()
            showMessage("Removed ${empty.size} empty folder(s)")
        }
    }

    // --- Local Wi-Fi / LAN Transfer ---

    fun openLanTransfer() = _uiState.update { it.copy(isLanTransferOpen = true) }
    fun closeLanTransfer() = _uiState.update { it.copy(isLanTransferOpen = false) }

    fun toggleLanServer() {
        if (_uiState.value.lanServerState.isRunning) {
            lanServer.stop()
            showMessage("Wi-Fi file server stopped")
        } else {
            val root = _uiState.value.focusedTab.currentDir
            lanServer.start(root)
        }
    }

    fun switchLanServerToCurrentFolder() {
        val root = _uiState.value.focusedTab.currentDir
        lanServer.start(root)
        showMessage("Sharing '${root.name}' over Wi-Fi")
    }

    // --- Archives Hub & Storage Analyzer ---

    fun refreshArchivesHub() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningArchives = true) }
            val roots = mutableListOf(FileSystemEngine.getAppWorkspaceDir(appContext))
            if (FileSystemEngine.hasAllFilesAccess()) {
                roots += FileSystemEngine.getInternalStorageDir()
            }
            val found = runCatching { FileSystemEngine.discoverArchives(roots) }.getOrDefault(emptyList())
            _uiState.update { it.copy(discoveredArchives = found, isScanningArchives = false) }
        }
    }

    fun refreshStorageSummary() {
        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingStorage = true) }
            val hasAccess = FileSystemEngine.hasAllFilesAccess()
            val rootDir = if (hasAccess) FileSystemEngine.getInternalStorageDir()
            else FileSystemEngine.getAppWorkspaceDir(appContext)
            val label = if (hasAccess) "Internal Storage" else "Ferrox Workspace"
            val summary = runCatching { FileSystemEngine.analyzeStorage(rootDir, label) }.getOrNull()
            _uiState.update { it.copy(storageSummary = summary, isAnalyzingStorage = false) }
            summary?.largeFiles?.let { large ->
                FileThumbnailEngine.prefetchFirstItems(appContext, large, targetPx = FileThumbnailEngine.LIST_THUMB_PX)
            }
        }
    }

    // --- Preferences ---

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefs.setThemeMode(mode) }
    fun setAccentPalette(palette: AccentPalette) = viewModelScope.launch { prefs.setAccentPalette(palette) }
    fun setRowDensity(density: RowDensity) = viewModelScope.launch { prefs.setRowDensity(density) }
    fun setUseTrashBin(enabled: Boolean) = viewModelScope.launch { prefs.setUseTrashBin(enabled) }
    fun setViewMode(mode: ViewMode) = viewModelScope.launch { prefs.setViewMode(mode) }
    fun toggleViewMode() {
        val next = if (_uiState.value.preferences.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        setViewMode(next)
    }
    fun setSort(field: SortField, order: SortOrder) = viewModelScope.launch { prefs.setSort(field, order) }
    fun setFoldersFirst(enabled: Boolean) = viewModelScope.launch { prefs.setFoldersFirst(enabled) }
    fun setShowHidden(enabled: Boolean) = viewModelScope.launch { prefs.setShowHidden(enabled) }
    fun setConfirmBeforeDelete(enabled: Boolean) = viewModelScope.launch { prefs.setConfirmBeforeDelete(enabled) }
    fun toggleCurrentFolderBookmark() = viewModelScope.launch {
        prefs.toggleBookmark(_uiState.value.focusedTab.currentDirPath)
    }
    fun addSafTreeUri(uriString: String) = viewModelScope.launch { prefs.addSafTreeUri(uriString) }
    fun removeSafTreeUri(uriString: String) = viewModelScope.launch { prefs.removeSafTreeUri(uriString) }

    // --- Concurrent Background Task Queue ---

    fun cancelTask(taskId: String) {
        taskJobs.remove(taskId)?.cancel()
        _uiState.update { state ->
            state.copy(
                activeTasks = state.activeTasks.filterNot { it.id == taskId },
                snackbarMessage = "Task cancelled"
            )
        }
    }

    private fun updateTaskProgress(taskId: String, currentItem: String, processed: Int, total: Int) {
        val fraction = if (total > 0) (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
        _uiState.update { state ->
            state.copy(
                activeTasks = state.activeTasks.map { task ->
                    if (task.id == taskId) {
                        task.copy(
                            currentItem = currentItem,
                            processedCount = processed,
                            totalCount = total,
                            progressFraction = fraction,
                            isIndeterminate = false
                        )
                    } else task
                }
            )
        }
    }

    private fun launchTask(
        title: String,
        indeterminate: Boolean = false,
        block: suspend (onProgress: (String, Int, Int) -> Unit) -> Unit
    ) {
        val taskId = "task_${UUID.randomUUID().toString().take(8)}"
        val initialTask = BackgroundTask(
            id = taskId,
            title = title,
            currentItem = "Preparing…",
            isIndeterminate = indeterminate
        )
        _uiState.update { it.copy(activeTasks = it.activeTasks + initialTask) }
        val job = viewModelScope.launch {
            try {
                block { item, done, total -> updateTaskProgress(taskId, item, done, total) }
            } catch (_: CancellationException) {
                // Handled cleanly
            } catch (e: Exception) {
                showMessage(e.message ?: "Operation failed")
            } finally {
                taskJobs.remove(taskId)
                _uiState.update { state ->
                    state.copy(activeTasks = state.activeTasks.filterNot { it.id == taskId })
                }
            }
        }
        taskJobs[taskId] = job
    }
}
