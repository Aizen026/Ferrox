package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FerroxPreferences
import com.example.data.UserPreferences
import com.example.engine.ArchiveEngine
import com.example.engine.ArchivePasswordRequiredException
import com.example.engine.FileSystemEngine
import com.example.model.ArchiveEntryItem
import com.example.model.ArchiveFormat
import com.example.model.ArchiveTestResult
import com.example.model.ClipboardState
import com.example.model.CreateArchiveConfig
import com.example.model.FileCategory
import com.example.model.FileHashes
import com.example.model.FileItem
import com.example.model.OperationProgress
import com.example.model.QuickStorageRoot
import com.example.model.SortField
import com.example.model.SortOrder
import com.example.model.StorageSummary
import com.example.model.ThemeMode
import com.example.model.ViewMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
}

data class PasswordPromptRequest(
    val archiveFile: File,
    val title: String,
    val errorMessage: String? = null,
    val onSubmit: (String) -> Unit
)

data class PropertiesSheetState(
    val item: FileItem,
    val hashes: FileHashes? = null,
    val isComputingHashes: Boolean = false,
    val hashError: String? = null
)

data class FerroxUiState(
    val activeTab: FerroxTab = FerroxTab.FILES,
    val preferences: UserPreferences = UserPreferences(),
    val hasAllFilesAccess: Boolean = false,
    val quickRoots: List<QuickStorageRoot> = emptyList(),
    val currentDirPath: String = "",
    val files: List<FileItem> = emptyList(),
    val isLoadingFiles: Boolean = false,
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    val searchCategoryFilter: FileCategory? = null,
    val searchResults: List<FileItem> = emptyList(),
    val isSearching: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val isSelectionMode: Boolean = false,
    val clipboard: ClipboardState = ClipboardState(),
    val archiveBrowser: ArchiveBrowserState? = null,
    val discoveredArchives: List<FileItem> = emptyList(),
    val isScanningArchives: Boolean = false,
    val storageSummary: StorageSummary? = null,
    val isAnalyzingStorage: Boolean = false,
    val operationProgress: OperationProgress? = null,
    val propertiesSheet: PropertiesSheetState? = null,
    val activeViewer: FileViewerState? = null,
    val archiveTestResult: ArchiveTestResult? = null,
    val passwordPrompt: PasswordPromptRequest? = null,
    val snackbarMessage: String? = null
) {
    val currentDir: File get() = File(currentDirPath)
    val isCurrentDirBookmarked: Boolean get() = currentDirPath in preferences.bookmarks
}

class FerroxViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = FerroxPreferences(appContext)

    private val _uiState = MutableStateFlow(FerroxUiState())
    val uiState: StateFlow<FerroxUiState> = _uiState.asStateFlow()

    private var activeOperationJob: Job? = null
    private var searchJob: Job? = null

    init {
        val hasAccess = FileSystemEngine.hasAllFilesAccess()
        val workspace = FileSystemEngine.getAppWorkspaceDir(appContext)
        val initialDir = if (hasAccess && FileSystemEngine.getInternalStorageDir().canRead()) {
            FileSystemEngine.getInternalStorageDir()
        } else {
            workspace
        }
        _uiState.update {
            it.copy(
                hasAllFilesAccess = hasAccess,
                quickRoots = FileSystemEngine.getQuickStorageRoots(appContext),
                currentDirPath = initialDir.absolutePath
            )
        }

        viewModelScope.launch {
            prefs.preferencesFlow.collect { userPrefs ->
                _uiState.update { it.copy(preferences = userPrefs) }
                refreshCurrentDirectory()
            }
        }
        refreshArchivesHub()
        refreshStorageSummary()
    }

    fun onPermissionStatusRefreshed() {
        val hasAccess = FileSystemEngine.hasAllFilesAccess()
        val previouslyHad = _uiState.value.hasAllFilesAccess
        _uiState.update {
            it.copy(
                hasAllFilesAccess = hasAccess,
                quickRoots = FileSystemEngine.getQuickStorageRoots(appContext)
            )
        }
        if (hasAccess && !previouslyHad) {
            navigateTo(FileSystemEngine.getInternalStorageDir().absolutePath)
            refreshArchivesHub()
            refreshStorageSummary()
        } else {
            refreshCurrentDirectory()
        }
    }

    fun selectTab(tab: FerroxTab) {
        _uiState.update { it.copy(activeTab = tab) }
        when (tab) {
            FerroxTab.ARCHIVES -> refreshArchivesHub()
            FerroxTab.STORAGE -> if (_uiState.value.storageSummary == null) refreshStorageSummary()
            else -> Unit
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun navigateTo(path: String) {
        val target = File(path)
        if (!target.exists() || !target.isDirectory) {
            showMessage("Folder is not accessible: ${target.name}")
            return
        }
        _uiState.update {
            it.copy(
                currentDirPath = target.absolutePath,
                selectedPaths = emptySet(),
                isSelectionMode = false,
                isSearchActive = false,
                searchQuery = "",
                searchCategoryFilter = null,
                activeTab = FerroxTab.FILES
            )
        }
        refreshCurrentDirectory()
    }

    fun canNavigateUp(): Boolean {
        val current = File(_uiState.value.currentDirPath)
        val workspaceRoot = FileSystemEngine.getAppWorkspaceDir(appContext).canonicalPath
        val internalRoot = FileSystemEngine.getInternalStorageDir().canonicalPath
        val canonicalCurrent = runCatching { current.canonicalPath }.getOrDefault(current.absolutePath)
        if (canonicalCurrent == workspaceRoot || canonicalCurrent == internalRoot || canonicalCurrent == "/") {
            return false
        }
        val parent = current.parentFile ?: return false
        return parent.canRead()
    }

    fun navigateUp(): Boolean {
        if (!canNavigateUp()) return false
        val parent = File(_uiState.value.currentDirPath).parentFile ?: return false
        navigateTo(parent.absolutePath)
        return true
    }

    fun refreshCurrentDirectory() {
        val state = _uiState.value
        val dir = File(state.currentDirPath)
        if (!dir.exists()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFiles = true) }
            val items = runCatching {
                FileSystemEngine.listDirectory(
                    dir = dir,
                    showHidden = state.preferences.showHiddenFiles,
                    sortField = state.preferences.sortField,
                    sortOrder = state.preferences.sortOrder,
                    foldersFirst = state.preferences.foldersFirst
                )
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(files = items, isLoadingFiles = false) }
        }
    }

    // --- Selection & Multi-Select ---

    fun toggleSelectionMode(forceValue: Boolean? = null) {
        _uiState.update { state ->
            val next = forceValue ?: !state.isSelectionMode
            state.copy(
                isSelectionMode = next,
                selectedPaths = if (next) state.selectedPaths else emptySet()
            )
        }
    }

    fun toggleItemSelection(path: String) {
        _uiState.update { state ->
            val updated = state.selectedPaths.toMutableSet()
            if (!updated.add(path)) updated.remove(path)
            state.copy(
                selectedPaths = updated,
                isSelectionMode = updated.isNotEmpty()
            )
        }
    }

    fun selectAllVisible() {
        val visible = if (_uiState.value.isSearchActive) _uiState.value.searchResults else _uiState.value.files
        _uiState.update {
            it.copy(
                selectedPaths = visible.map { item -> item.path }.toSet(),
                isSelectionMode = visible.isNotEmpty()
            )
        }
    }

    fun invertSelection() {
        val visible = if (_uiState.value.isSearchActive) _uiState.value.searchResults else _uiState.value.files
        val allPaths = visible.map { it.path }.toSet()
        _uiState.update { state ->
            val inverted = allPaths - state.selectedPaths
            state.copy(
                selectedPaths = inverted,
                isSelectionMode = inverted.isNotEmpty()
            )
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet(), isSelectionMode = false) }
    }

    // --- Search ---

    fun setSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (active) it.searchQuery else "",
                searchCategoryFilter = if (active) it.searchCategoryFilter else null,
                searchResults = if (active) it.searchResults else emptyList()
            )
        }
        if (active) runSearch()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        runSearch()
    }

    fun updateSearchCategory(category: FileCategory?) {
        _uiState.update { it.copy(searchCategoryFilter = category) }
        runSearch()
    }

    private fun runSearch() {
        searchJob?.cancel()
        val state = _uiState.value
        if (!state.isSearchActive) return
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            val results = FileSystemEngine.searchRecursive(
                rootDir = state.currentDir,
                query = state.searchQuery,
                categoryFilter = state.searchCategoryFilter,
                showHidden = state.preferences.showHiddenFiles
            )
            _uiState.update { it.copy(searchResults = results, isSearching = false) }
        }
    }

    // --- File Operations ---

    fun createFolder(name: String) {
        viewModelScope.launch {
            runCatching {
                FileSystemEngine.createFolder(_uiState.value.currentDir, name)
            }.onSuccess {
                refreshCurrentDirectory()
                showMessage("Folder '${it.name}' created")
            }.onFailure {
                showMessage(it.message ?: "Could not create folder")
            }
        }
    }

    fun createFile(name: String, initialContent: String = "") {
        viewModelScope.launch {
            runCatching {
                FileSystemEngine.createTextFile(_uiState.value.currentDir, name, initialContent)
            }.onSuccess { created ->
                refreshCurrentDirectory()
                showMessage("File '${created.name}' created")
                openTextViewer(created)
            }.onFailure {
                showMessage(it.message ?: "Could not create file")
            }
        }
    }

    fun importUri(uri: Uri) {
        launchOperation("Importing file", indeterminate = true) {
            val imported = FileSystemEngine.importDocumentUri(appContext, uri, _uiState.value.currentDir)
            refreshCurrentDirectory()
            refreshArchivesHub()
            showMessage("Imported '${imported.name}'")
        }
    }

    fun openExternalArchiveUri(uri: Uri) {
        launchOperation("Opening archive", indeterminate = true) {
            val cached = FileSystemEngine.copyContentUriToCache(appContext, uri)
            if (ArchiveFormat.detect(cached.name) != null) {
                openArchiveBrowser(cached)
            } else if (FileSystemEngine.isImagePreviewable(cached.name)) {
                openImageViewer(cached)
            } else if (FileSystemEngine.isTextPreviewable(cached.name)) {
                openTextViewer(cached)
            } else {
                openHexViewer(cached)
            }
        }
    }

    fun renameFile(item: FileItem, newName: String) {
        viewModelScope.launch {
            runCatching {
                FileSystemEngine.renameItem(item.file, newName)
            }.onSuccess {
                refreshCurrentDirectory()
                refreshArchivesHub()
                showMessage("Renamed to '${it.name}'")
            }.onFailure {
                showMessage(it.message ?: "Rename failed")
            }
        }
    }

    fun batchRenameSelected(prefix: String) {
        val files = _uiState.value.selectedPaths.map { File(it) }.filter { it.exists() }
        if (files.isEmpty()) return
        launchOperation("Batch renaming ${files.size} items", indeterminate = true) {
            val count = FileSystemEngine.batchRename(files, prefix)
            clearSelection()
            refreshCurrentDirectory()
            showMessage("Renamed $count item(s) with prefix '$prefix'")
        }
    }

    fun copyToClipboard(paths: List<String>, isCut: Boolean) {
        if (paths.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(sourcePaths = paths, isCut = isCut),
                selectedPaths = emptySet(),
                isSelectionMode = false,
                snackbarMessage = if (isCut) "${paths.size} item(s) cut — navigate and Paste"
                else "${paths.size} item(s) copied — navigate and Paste"
            )
        }
    }

    fun clearClipboard() {
        _uiState.update { it.copy(clipboard = ClipboardState()) }
    }

    fun pasteClipboardHere() {
        val clip = _uiState.value.clipboard
        if (clip.isEmpty) return
        val destDir = _uiState.value.currentDir
        val sources = clip.sourcePaths.map { File(it) }
        launchOperation(if (clip.isCut) "Moving files" else "Copying files") {
            FileSystemEngine.copyOrMoveItems(
                sources = sources,
                destDir = destDir,
                isMove = clip.isCut
            ) { name, done, total ->
                updateProgress(name, done, total)
            }
            if (clip.isCut) clearClipboard()
            refreshCurrentDirectory()
            refreshArchivesHub()
            showMessage("${if (clip.isCut) "Moved" else "Copied"} ${sources.size} item(s)")
        }
    }

    fun deletePaths(paths: List<String>) {
        if (paths.isEmpty()) return
        val files = paths.map { File(it) }
        launchOperation("Deleting items") {
            FileSystemEngine.deleteItems(files) { name, done, total ->
                updateProgress(name, done, total)
            }
            clearSelection()
            refreshCurrentDirectory()
            refreshArchivesHub()
            showMessage("Deleted ${files.size} item(s)")
        }
    }

    // --- Archive Operations (ZArchiver Workflow) ---

    fun compressFiles(sourcePaths: List<String>, config: CreateArchiveConfig) {
        val sources = sourcePaths.map { File(it) }.filter { it.exists() }
        if (sources.isEmpty()) {
            showMessage("No files selected to compress.")
            return
        }
        val destDir = _uiState.value.currentDir
        launchOperation("Compressing ${config.format.label}") {
            val outFile = ArchiveEngine.createArchive(
                sources = sources,
                destinationDir = destDir,
                config = config
            ) { current, done, total ->
                updateProgress(current, done, total)
            }
            clearSelection()
            refreshCurrentDirectory()
            refreshArchivesHub()
            showMessage("Created '${outFile.name}' (${FileSystemEngine.formatBytes(outFile.length())})")
        }
    }

    fun extractArchiveHere(archiveFile: File, password: String? = null) {
        val destDir = archiveFile.parentFile ?: _uiState.value.currentDir
        performExtract(archiveFile, destDir, password, selectedEntries = null)
    }

    fun extractArchiveToSubfolder(archiveFile: File, password: String? = null) {
        val parent = archiveFile.parentFile ?: _uiState.value.currentDir
        val folderName = archiveFile.name
            .removeSuffix(".tar.gz")
            .removeSuffix(".tgz")
            .substringBeforeLast('.')
            .ifBlank { "${archiveFile.name}_extracted" }
        val destDir = FileSystemEngine.resolveUniqueFile(parent, folderName)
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

    private fun performExtract(
        archiveFile: File,
        destDir: File,
        password: String?,
        selectedEntries: Set<String>?
    ) {
        launchOperation("Extracting ${archiveFile.name}") {
            try {
                val count = ArchiveEngine.extractArchive(
                    archiveFile = archiveFile,
                    destDir = destDir,
                    password = password,
                    selectedEntryPaths = selectedEntries
                ) { current, done, total ->
                    updateProgress(current, done, total)
                }
                refreshCurrentDirectory()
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
        launchOperation("Testing ${archiveFile.name}", indeterminate = true) {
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

    fun dismissArchiveTestResult() {
        _uiState.update { it.copy(archiveTestResult = null) }
    }

    fun dismissPasswordPrompt() {
        _uiState.update { it.copy(passwordPrompt = null) }
    }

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
            runCatching {
                ArchiveEngine.listEntries(archiveFile, password)
            }.onSuccess { entries ->
                _uiState.update { state ->
                    state.copy(
                        archiveBrowser = state.archiveBrowser?.copy(
                            allEntries = entries,
                            isLoading = false
                        )
                    )
                }
            }.onFailure { err ->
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

    fun closeArchiveBrowser() {
        _uiState.update { it.copy(archiveBrowser = null) }
    }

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
        val parent = browser.currentInternalPath.substringBeforeLast('/', "")
        navigateInsideArchive(parent)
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
        launchOperation("Reading ${entry.name}", indeterminate = true) {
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
        launchOperation("Updating ${browser.archiveFile.name}", indeterminate = true) {
            ArchiveEngine.removeEntriesFromZip(browser.archiveFile, targets, browser.password)
            openArchiveBrowser(browser.archiveFile, browser.password)
            refreshCurrentDirectory()
            showMessage("Removed ${targets.size} entry(s) from archive")
        }
    }

    fun extractSelectedEntriesFromOpenArchive() {
        val browser = _uiState.value.archiveBrowser ?: return
        val destDir = browser.archiveFile.parentFile ?: _uiState.value.currentDir
        val selected = browser.selectedEntryPaths.takeIf { it.isNotEmpty() }
        performExtract(browser.archiveFile, destDir, browser.password, selected)
    }

    fun addClipboardFilesToOpenZip() {
        val browser = _uiState.value.archiveBrowser ?: return
        val clip = _uiState.value.clipboard
        if (!browser.canMutateZip || clip.isEmpty) return
        val filesToAdd = clip.sourcePaths.map { File(it) }.filter { it.exists() }
        if (filesToAdd.isEmpty()) return
        launchOperation("Adding ${filesToAdd.size} item(s) to ${browser.archiveFile.name}", indeterminate = true) {
            ArchiveEngine.addFilesToZip(
                archiveFile = browser.archiveFile,
                filesToAdd = filesToAdd,
                targetFolderInsideZip = browser.currentInternalPath,
                password = browser.password
            )
            if (clip.isCut) clearClipboard()
            openArchiveBrowser(browser.archiveFile, browser.password)
            refreshCurrentDirectory()
            showMessage("Added ${filesToAdd.size} item(s) to '${browser.archiveFile.name}'")
        }
    }

    // --- Built-in Viewers & Properties / Checksum Inspector ---

    fun openTextViewer(file: File) {
        viewModelScope.launch {
            runCatching {
                FileSystemEngine.readTextPreview(file)
            }.onSuccess { (text, truncated) ->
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
            }.onFailure {
                showMessage("Could not open text file: ${it.message}")
            }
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
            runCatching {
                FileSystemEngine.saveTextFile(file, viewer.content)
            }.onSuccess {
                _uiState.update { state ->
                    val current = state.activeViewer as? FileViewerState.TextViewer
                    state.copy(
                        activeViewer = current?.copy(
                            isDirty = false,
                            subtitle = "${FileSystemEngine.formatBytes(file.length())} · Saved"
                        )
                    )
                }
                refreshCurrentDirectory()
                showMessage("Saved '${file.name}'")
            }.onFailure {
                showMessage("Save failed: ${it.message}")
            }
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

    fun openHexViewer(file: File) {
        viewModelScope.launch {
            runCatching {
                FileSystemEngine.readHexPreview(file)
            }.onSuccess { lines ->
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
            }.onFailure {
                showMessage("Hex viewer failed: ${it.message}")
            }
        }
    }

    fun closeViewer() {
        _uiState.update { it.copy(activeViewer = null) }
    }

    fun openPropertiesSheet(item: FileItem) {
        _uiState.update { it.copy(propertiesSheet = PropertiesSheetState(item = item)) }
        if (item.isDirectory && item.childCount < 0) {
            viewModelScope.launch {
                val counted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    FileSystemEngine.toFileItem(item.file, countChildren = true)
                }
                _uiState.update { state ->
                    if (state.propertiesSheet?.item?.path == item.path) {
                        state.copy(propertiesSheet = state.propertiesSheet.copy(item = counted))
                    } else state
                }
            }
        }
    }

    fun closePropertiesSheet() {
        _uiState.update { it.copy(propertiesSheet = null) }
    }

    fun computeHashesForProperties() {
        val prop = _uiState.value.propertiesSheet ?: return
        if (prop.item.isDirectory || prop.isComputingHashes) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(propertiesSheet = prop.copy(isComputingHashes = true, hashError = null))
            }
            runCatching {
                FileSystemEngine.computeHashes(prop.item.file)
            }.onSuccess { hashes ->
                _uiState.update { state ->
                    state.copy(
                        propertiesSheet = state.propertiesSheet?.copy(
                            hashes = hashes,
                            isComputingHashes = false
                        )
                    )
                }
            }.onFailure { err ->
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
            val summary = runCatching {
                FileSystemEngine.analyzeStorage(rootDir, label)
            }.getOrNull()
            _uiState.update { it.copy(storageSummary = summary, isAnalyzingStorage = false) }
        }
    }

    // --- Preferences ---

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefs.setThemeMode(mode) }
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
        val path = _uiState.value.currentDirPath
        prefs.toggleBookmark(path)
    }
    fun addSafTreeUri(uriString: String) = viewModelScope.launch { prefs.addSafTreeUri(uriString) }
    fun removeSafTreeUri(uriString: String) = viewModelScope.launch { prefs.removeSafTreeUri(uriString) }

    // --- Operation Progress Wrapper ---

    fun cancelActiveOperation() {
        activeOperationJob?.cancel()
        activeOperationJob = null
        _uiState.update { it.copy(operationProgress = null, snackbarMessage = "Operation cancelled") }
    }

    private fun updateProgress(currentItem: String, processed: Int, total: Int) {
        val fraction = if (total > 0) (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
        _uiState.update { state ->
            state.copy(
                operationProgress = state.operationProgress?.copy(
                    currentItem = currentItem,
                    processedCount = processed,
                    totalCount = total,
                    progressFraction = fraction,
                    isIndeterminate = false
                )
            )
        }
    }

    private fun launchOperation(
        title: String,
        indeterminate: Boolean = false,
        block: suspend () -> Unit
    ) {
        activeOperationJob?.cancel()
        activeOperationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = OperationProgress(
                        title = title,
                        currentItem = "Preparing…",
                        isIndeterminate = indeterminate
                    )
                )
            }
            try {
                block()
            } catch (_: CancellationException) {
                // Handled by cancelActiveOperation
            } catch (e: Exception) {
                showMessage(e.message ?: "Operation failed")
            } finally {
                _uiState.update { it.copy(operationProgress = null) }
            }
        }
    }
}
