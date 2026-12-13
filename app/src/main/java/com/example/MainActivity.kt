package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.FileSystemEngine
import com.example.model.ArchiveFormat
import com.example.model.FileItem
import com.example.ui.components.ArchiveActionsSheet
import com.example.ui.components.ArchivePasswordDialog
import com.example.ui.components.ArchiveTestResultDialog
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.CreateArchiveDialog
import com.example.ui.components.DirectoryPickerDialog
import com.example.ui.components.FileActionsSheet
import com.example.ui.components.SingleTextInputDialog
import com.example.ui.components.SortOptionsSheet
import com.example.ui.screens.ApkInspectorSheet
import com.example.ui.screens.ArchiveBrowserScreen
import com.example.ui.screens.ArchivesHubScreen
import com.example.ui.screens.CleanerScreen
import com.example.ui.screens.FileBrowserScreen
import com.example.ui.screens.FileViewerOverlay
import com.example.ui.screens.LanTransferScreen
import com.example.ui.screens.PropertiesAndChecksumSheet
import com.example.ui.screens.SafTreeBrowserScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageAnalyzerScreen
import com.example.ui.screens.TrashManagerScreen
import com.example.ui.theme.FerroxTheme
import com.example.viewmodel.FerroxTab
import com.example.viewmodel.FerroxViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class MainActivity : ComponentActivity() {
    private val incomingExternalUri = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureIncomingIntent(intent)
        setContent {
            val viewModel: FerroxViewModel = viewModel()
            val pendingUri by incomingExternalUri.collectAsStateWithLifecycle()
            LaunchedEffect(pendingUri) {
                pendingUri?.let { uri ->
                    incomingExternalUri.value = null
                    viewModel.openExternalArchiveUri(uri)
                }
            }
            FerroxRootApp(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        captureIncomingIntent(intent)
    }

    private fun captureIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                incomingExternalUri.value = uri
            }
        }
    }
}

private fun tabIcons(tab: FerroxTab): Pair<ImageVector, ImageVector> = when (tab) {
    FerroxTab.FILES -> Icons.Filled.Folder to Icons.Outlined.Folder
    FerroxTab.ARCHIVES -> Icons.Filled.FolderZip to Icons.Outlined.FolderZip
    FerroxTab.STORAGE -> Icons.Filled.PieChart to Icons.Outlined.PieChart
    FerroxTab.SETTINGS -> Icons.Filled.Settings to Icons.Outlined.Settings
}

@Composable
fun FerroxRootApp(viewModel: FerroxViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Modal UI triggers
    var archiveActionTarget by remember { mutableStateOf<FileItem?>(null) }
    var fileActionTarget by remember { mutableStateOf<FileItem?>(null) }
    var compressTargetPaths by remember { mutableStateOf<List<String>?>(null) }
    var extractCustomTarget by remember { mutableStateOf<File?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var deleteTargetPaths by remember { mutableStateOf<List<String>?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var activeSafTreeUri by remember { mutableStateOf<String?>(null) }

    // Refresh permission state when returning from Android System Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onPermissionStatusRefreshed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        uiState.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // SAF OpenDocument launcher (zero-permission file import)
    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importUri(uri)
    }

    // SAF OpenDocumentTree launcher (mount external folders)
    val mountTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.addSafTreeUri(uri.toString())
            viewModel.showMessage("Mounted SAF folder")
        }
    }

    val requestAllFilesAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            runCatching { context.startActivity(intent) }.onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        }
    }

    val openExternalFile: (File) -> Unit = { file ->
        runCatching {
            val intent = FileSystemEngine.buildOpenIntent(context, file)
            context.startActivity(Intent.createChooser(intent, "Open ${file.name}"))
        }.onFailure {
            viewModel.showMessage("No compatible app installed for ${file.extension.uppercase()}")
        }
    }

    val shareFiles: (List<File>) -> Unit = { files ->
        val regular = files.filter { it.isFile }
        if (regular.isEmpty()) {
            viewModel.showMessage("Compress folders first before sharing")
        } else {
            runCatching {
                val intent = FileSystemEngine.buildShareIntent(context, regular)
                context.startActivity(Intent.createChooser(intent, "Share via"))
            }.onFailure {
                viewModel.showMessage("Unable to share selected file(s)")
            }
        }
    }

    val openInternalViewerForFile: (FileItem) -> Unit = { item ->
        when {
            FileSystemEngine.isPdfPreviewable(item.name) -> viewModel.openPdfViewer(item.file)
            FileSystemEngine.isImagePreviewable(item.name) -> viewModel.openImageViewer(item.file)
            FileSystemEngine.isAudioPreviewable(item.name) -> viewModel.openAudioViewer(item.file)
            FileSystemEngine.isVideoPreviewable(item.name) -> viewModel.openVideoViewer(item.file)
            FileSystemEngine.isTextPreviewable(item.name) -> viewModel.openTextViewer(item.file)
            else -> viewModel.openHexViewer(item.file)
        }
    }

    val requestDelete: (List<String>) -> Unit = { paths ->
        if (uiState.preferences.confirmBeforeDelete) {
            deleteTargetPaths = paths
        } else {
            viewModel.deletePaths(paths)
        }
    }

    // Back handling on main browser — disables itself at storage root so Android exits cleanly
    val canGoUp = uiState.focusedTab.canNavigateUp
    val hasFullOverlay = uiState.activeViewer != null ||
        uiState.archiveBrowser != null ||
        uiState.isTrashOpen ||
        uiState.isCleanerOpen ||
        uiState.isLanTransferOpen ||
        activeSafTreeUri != null

    BackHandler(
        enabled = !hasFullOverlay &&
            (uiState.isSelectionMode || uiState.isSearchActive || uiState.activeTab != FerroxTab.FILES || canGoUp)
    ) {
        when {
            uiState.isSelectionMode -> viewModel.clearSelection()
            uiState.isSearchActive -> viewModel.setSearchActive(false)
            uiState.activeTab != FerroxTab.FILES -> viewModel.selectTab(FerroxTab.FILES)
            else -> viewModel.navigateUp()
        }
    }

    FerroxTheme(
        themeMode = uiState.preferences.themeMode,
        accentPalette = uiState.preferences.accentPalette
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                val screenContent: @Composable (Modifier) -> Unit = { contentModifier ->
                    when (uiState.activeTab) {
                        FerroxTab.FILES -> FileBrowserScreen(
                            uiState = uiState,
                            onNavigateUpForTab = { tabId -> viewModel.navigateUp(tabId) },
                            onNavigateToForTab = { path, tabId -> viewModel.navigateTo(path, tabId) },
                            onSelectBrowserTab = viewModel::selectBrowserTab,
                            onAddBrowserTab = { viewModel.openNewBrowserTab() },
                            onCloseBrowserTab = viewModel::closeBrowserTab,
                            onToggleSplitPane = viewModel::toggleSplitPane,
                            onFocusPane = viewModel::setFocusedPane,
                            onToggleSearch = { active -> viewModel.setSearchActive(active) },
                            onSearchQueryChange = { q -> viewModel.updateSearchQuery(q) },
                            onSearchCategoryChange = { cat -> viewModel.updateSearchCategory(cat) },
                            onToggleViewMode = viewModel::toggleViewMode,
                            onOpenSortSheet = { showSortSheet = true },
                            onOpenLanTransfer = viewModel::openLanTransfer,
                            onToggleBookmark = viewModel::toggleCurrentFolderBookmark,
                            onToggleSelectionMode = { viewModel.toggleSelectionMode() },
                            onToggleItemSelection = { path, tabId -> viewModel.toggleItemSelection(path, tabId) },
                            onSelectAll = { viewModel.selectAllVisible() },
                            onInvertSelection = { viewModel.invertSelection() },
                            onClearSelection = { viewModel.clearSelection() },
                            onBatchRenameSelected = { showBatchRenameDialog = true },
                            onItemClick = { item, tabId ->
                                when {
                                    item.isDirectory -> viewModel.navigateTo(item.path, tabId)
                                    item.isArchive -> archiveActionTarget = item
                                    FileSystemEngine.isPdfPreviewable(item.name) -> viewModel.openPdfViewer(item.file)
                                    FileSystemEngine.isImagePreviewable(item.name) -> viewModel.openImageViewer(item.file)
                                    FileSystemEngine.isAudioPreviewable(item.name) -> viewModel.openAudioViewer(item.file)
                                    FileSystemEngine.isVideoPreviewable(item.name) -> viewModel.openVideoViewer(item.file)
                                    FileSystemEngine.isTextPreviewable(item.name) -> viewModel.openTextViewer(item.file)
                                    else -> fileActionTarget = item
                                }
                            },
                            onItemMoreClick = { item ->
                                if (item.isArchive) archiveActionTarget = item
                                else fileActionTarget = item
                            },
                            onRequestAllFilesAccess = requestAllFilesAccess,
                            onImportFileClick = { importFileLauncher.launch(arrayOf("*/*")) },
                            onNewFolderClick = { showNewFolderDialog = true },
                            onNewFileClick = { showNewFileDialog = true },
                            onCopySelected = { viewModel.copyToClipboard(uiState.selectedPaths.toList(), isCut = false) },
                            onCutSelected = { viewModel.copyToClipboard(uiState.selectedPaths.toList(), isCut = true) },
                            onCompressSelected = { compressTargetPaths = uiState.selectedPaths.toList() },
                            onBatchExtractSelected = { viewModel.batchExtractArchives(uiState.selectedPaths.toList()) },
                            onSendToOtherPane = { viewModel.transferToOtherPane(uiState.selectedPaths.toList(), isMove = false) },
                            onDeleteSelected = { requestDelete(uiState.selectedPaths.toList()) },
                            onShareSelected = { shareFiles(uiState.selectedPaths.map { File(it) }) },
                            onPasteHere = { viewModel.pasteClipboardHere() },
                            onClearClipboard = viewModel::clearClipboard,
                            onCancelTask = viewModel::cancelTask,
                            modifier = contentModifier
                        )

                        FerroxTab.ARCHIVES -> ArchivesHubScreen(
                            archives = uiState.discoveredArchives,
                            isScanning = uiState.isScanningArchives,
                            onRefresh = viewModel::refreshArchivesHub,
                            onOpenArchive = { viewModel.openArchiveBrowser(it.file) },
                            onExtractArchive = { viewModel.extractArchiveToSubfolder(it.file) },
                            onTestArchive = { viewModel.testArchiveIntegrity(it.file) },
                            onShowArchiveActions = { archiveActionTarget = it },
                            modifier = contentModifier
                        )

                        FerroxTab.STORAGE -> StorageAnalyzerScreen(
                            summary = uiState.storageSummary,
                            isAnalyzing = uiState.isAnalyzingStorage,
                            trashCount = uiState.trashItems.size,
                            lanServerRunning = uiState.lanServerState.isRunning,
                            bookmarks = uiState.preferences.bookmarks,
                            safTreeUris = uiState.preferences.safTreeUris,
                            onRefresh = viewModel::refreshStorageSummary,
                            onOpenTrash = viewModel::openTrashBin,
                            onOpenCleaner = viewModel::openCleaner,
                            onOpenLanTransfer = viewModel::openLanTransfer,
                            onNavigateToPath = { path -> viewModel.navigateTo(path) },
                            onOpenLargeFile = { item ->
                                if (item.isArchive) archiveActionTarget = item
                                else fileActionTarget = item
                            },
                            onMountSafFolder = { mountTreeLauncher.launch(null) },
                            onOpenSafFolder = { uriStr -> activeSafTreeUri = uriStr },
                            onRemoveSafFolder = viewModel::removeSafTreeUri,
                            modifier = contentModifier
                        )

                        FerroxTab.SETTINGS -> SettingsScreen(
                            preferences = uiState.preferences,
                            hasAllFilesAccess = uiState.hasAllFilesAccess,
                            onSelectTheme = viewModel::setThemeMode,
                            onSelectAccentPalette = viewModel::setAccentPalette,
                            onSelectRowDensity = viewModel::setRowDensity,
                            onSelectViewMode = viewModel::setViewMode,
                            onToggleFoldersFirst = viewModel::setFoldersFirst,
                            onToggleShowHidden = viewModel::setShowHidden,
                            onToggleUseTrashBin = viewModel::setUseTrashBin,
                            onToggleConfirmDelete = viewModel::setConfirmBeforeDelete,
                            onRequestAllFilesAccess = requestAllFilesAccess,
                            modifier = contentModifier
                        )
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                FerroxTab.entries.forEach { tab ->
                                    val selected = uiState.activeTab == tab
                                    val (filled, outlined) = tabIcons(tab)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) filled else outlined,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    if (useNavRail) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                FerroxTab.entries.forEach { tab ->
                                    val selected = uiState.activeTab == tab
                                    val (filled, outlined) = tabIcons(tab)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) filled else outlined,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                                    )
                                }
                            }
                            screenContent(Modifier.weight(1f).fillMaxHeight())
                        }
                    } else {
                        screenContent(Modifier.fillMaxSize().padding(innerPadding))
                    }
                }
            }

            // Full-screen SAF Mounted Folder Browser overlay
            activeSafTreeUri?.let { treeUri ->
                SafTreeBrowserScreen(
                    rootTreeUriString = treeUri,
                    onImportDocument = { uri -> viewModel.importUri(uri) },
                    onOpenArchiveUri = { uri ->
                        activeSafTreeUri = null
                        viewModel.openExternalArchiveUri(uri)
                    },
                    onClose = { activeSafTreeUri = null }
                )
            }

            // Full-screen Recycle Bin overlay
            if (uiState.isTrashOpen) {
                TrashManagerScreen(
                    items = uiState.trashItems,
                    onRestore = viewModel::restoreTrashItem,
                    onDeletePermanently = viewModel::deleteTrashItemPermanently,
                    onEmptyTrash = viewModel::emptyTrash,
                    onClose = viewModel::closeTrashBin
                )
            }

            // Full-screen Duplicate & Empty Folder Cleaner overlay
            if (uiState.isCleanerOpen) {
                CleanerScreen(
                    result = uiState.cleanerResult,
                    isScanning = uiState.isScanningCleaner,
                    onRescan = viewModel::runCleanerScan,
                    onCleanDuplicateGroup = viewModel::cleanDuplicateGroup,
                    onCleanEmptyFolders = viewModel::cleanAllEmptyFolders,
                    onClose = viewModel::closeCleaner
                )
            }

            // Full-screen Local Wi-Fi Transfer overlay
            if (uiState.isLanTransferOpen) {
                LanTransferScreen(
                    serverState = uiState.lanServerState,
                    currentFolderName = uiState.focusedTab.title,
                    onToggleServer = viewModel::toggleLanServer,
                    onShareCurrentFolder = viewModel::switchLanServerToCurrentFolder,
                    onCopyUrl = { url -> viewModel.showMessage("Copied $url") },
                    onClose = viewModel::closeLanTransfer
                )
            }

            // Full-screen In-Archive Virtual Browser overlay
            uiState.archiveBrowser?.let { browser ->
                ArchiveBrowserScreen(
                    browser = browser,
                    clipboardCount = uiState.clipboard.count,
                    onNavigateUpInside = viewModel::navigateUpInsideArchive,
                    onNavigateInside = viewModel::navigateInsideArchive,
                    onToggleEntrySelection = viewModel::toggleArchiveEntrySelection,
                    onPreviewEntry = { entry -> viewModel.previewArchiveEntry(entry) },
                    onExtractSelectedOrAll = viewModel::extractSelectedEntriesFromOpenArchive,
                    onPasteIntoZip = viewModel::addClipboardFilesToOpenZip,
                    onDeleteSelectedFromZip = viewModel::removeSelectedEntriesFromOpenZip,
                    onTestIntegrity = { viewModel.testArchiveIntegrity(browser.archiveFile, browser.password) },
                    onClose = viewModel::closeArchiveBrowser
                )
            }

            // Full-screen Built-in Text/Code/Image/Hex/PDF/Audio/Video Viewer overlay
            uiState.activeViewer?.let { viewer ->
                FileViewerOverlay(
                    viewer = viewer,
                    onUpdateText = viewModel::updateTextViewerContent,
                    onSaveText = viewModel::saveTextViewerFile,
                    onClose = viewModel::closeViewer
                )
            }

            // --- Bottom Sheets & Dialogs ---

            archiveActionTarget?.let { item ->
                ArchiveActionsSheet(
                    item = item,
                    isSplitPane = uiState.isSplitPane,
                    onDismiss = { archiveActionTarget = null },
                    onViewArchive = { viewModel.openArchiveBrowser(item.file) },
                    onExtractHere = { viewModel.extractArchiveHere(item.file) },
                    onExtractSubfolder = { viewModel.extractArchiveToSubfolder(item.file) },
                    onExtractOtherPane = { viewModel.extractArchiveToOtherPane(item.file) },
                    onExtractCustom = { extractCustomTarget = item.file },
                    onConvertArchive = { viewModel.openConvertArchiveDialog(item) },
                    onInspectApk = { viewModel.inspectApk(item.file) },
                    onTestIntegrity = { viewModel.testArchiveIntegrity(item.file) },
                    onProperties = { viewModel.openPropertiesSheet(item) },
                    onShare = { shareFiles(listOf(item.file)) },
                    onRename = { renameTarget = item },
                    onDelete = { requestDelete(listOf(item.path)) }
                )
            }

            fileActionTarget?.let { item ->
                FileActionsSheet(
                    item = item,
                    onDismiss = { fileActionTarget = null },
                    onOpenInternal = { openInternalViewerForFile(item) },
                    onOpenExternal = { openExternalFile(item.file) },
                    onInspectHex = { viewModel.openHexViewer(item.file) },
                    onCompress = { compressTargetPaths = listOf(item.path) },
                    onCopy = { viewModel.copyToClipboard(listOf(item.path), isCut = false) },
                    onCut = { viewModel.copyToClipboard(listOf(item.path), isCut = true) },
                    onRename = { renameTarget = item },
                    onShare = { shareFiles(listOf(item.file)) },
                    onProperties = { viewModel.openPropertiesSheet(item) },
                    onDelete = { requestDelete(listOf(item.path)) }
                )
            }

            uiState.apkInspection?.let { apkInfo ->
                ApkInspectorSheet(
                    info = apkInfo,
                    onCopyText = viewModel::showMessage,
                    onDismiss = viewModel::closeApkInspector
                )
            }

            uiState.propertiesSheet?.let { propState ->
                PropertiesAndChecksumSheet(
                    state = propState,
                    onComputeHashes = viewModel::computeHashesForProperties,
                    onCopyText = { label, _ -> viewModel.showMessage("$label copied to clipboard") },
                    onDismiss = viewModel::closePropertiesSheet
                )
            }

            compressTargetPaths?.let { paths ->
                CreateArchiveDialog(
                    sourcePaths = paths,
                    onDismiss = { compressTargetPaths = null },
                    onCreate = { cfg ->
                        compressTargetPaths = null
                        viewModel.compressFiles(paths, cfg)
                    }
                )
            }

            uiState.convertArchiveTarget?.let { srcArchive ->
                val defaultTargetFmt = if (srcArchive.archiveFormat == ArchiveFormat.ZIP) ArchiveFormat.SEVEN_Z else ArchiveFormat.ZIP
                CreateArchiveDialog(
                    sourcePaths = listOf(srcArchive.path),
                    dialogTitle = "Convert Archive",
                    confirmLabel = "Convert",
                    defaultFormat = defaultTargetFmt,
                    onDismiss = viewModel::dismissConvertArchiveDialog,
                    onCreate = { cfg ->
                        viewModel.convertArchive(srcArchive.file, cfg)
                    }
                )
            }

            extractCustomTarget?.let { archiveFile ->
                DirectoryPickerDialog(
                    initialDir = archiveFile.parentFile ?: uiState.currentDir,
                    title = "Extract ${archiveFile.name} to…",
                    onDismiss = { extractCustomTarget = null },
                    onSelectDir = { destDir ->
                        extractCustomTarget = null
                        viewModel.extractArchiveToCustomDir(archiveFile, destDir)
                    }
                )
            }

            renameTarget?.let { item ->
                SingleTextInputDialog(
                    title = "Rename",
                    label = "New name",
                    initialValue = item.name,
                    confirmLabel = "Rename",
                    onDismiss = { renameTarget = null },
                    onConfirm = { newName ->
                        renameTarget = null
                        viewModel.renameFile(item, newName)
                    }
                )
            }

            if (showNewFolderDialog) {
                SingleTextInputDialog(
                    title = "New Folder",
                    label = "Folder name",
                    confirmLabel = "Create",
                    onDismiss = { showNewFolderDialog = false },
                    onConfirm = { name ->
                        showNewFolderDialog = false
                        viewModel.createFolder(name)
                    }
                )
            }

            if (showNewFileDialog) {
                SingleTextInputDialog(
                    title = "New Text / Code File",
                    label = "File name (e.g. notes.md, main.rs)",
                    confirmLabel = "Create",
                    onDismiss = { showNewFileDialog = false },
                    onConfirm = { name ->
                        showNewFileDialog = false
                        viewModel.createFile(name)
                    }
                )
            }

            if (showBatchRenameDialog) {
                SingleTextInputDialog(
                    title = "Batch Rename (${uiState.selectedPaths.size} items)",
                    label = "Prefix (produces prefix_01, prefix_02…)",
                    confirmLabel = "Rename All",
                    onDismiss = { showBatchRenameDialog = false },
                    onConfirm = { prefix ->
                        showBatchRenameDialog = false
                        viewModel.batchRenameSelected(prefix)
                    }
                )
            }

            deleteTargetPaths?.let { paths ->
                ConfirmDeleteDialog(
                    itemCount = paths.size,
                    firstItemName = File(paths.first()).name,
                    useTrashBin = uiState.preferences.useTrashBin,
                    onDismiss = { deleteTargetPaths = null },
                    onConfirm = {
                        deleteTargetPaths = null
                        viewModel.deletePaths(paths)
                    }
                )
            }

            if (showSortSheet) {
                SortOptionsSheet(
                    currentField = uiState.preferences.sortField,
                    currentOrder = uiState.preferences.sortOrder,
                    foldersFirst = uiState.preferences.foldersFirst,
                    showHidden = uiState.preferences.showHiddenFiles,
                    onSelectSort = viewModel::setSort,
                    onToggleFoldersFirst = viewModel::setFoldersFirst,
                    onToggleHidden = viewModel::setShowHidden,
                    onDismiss = { showSortSheet = false }
                )
            }

            uiState.passwordPrompt?.let { req ->
                ArchivePasswordDialog(
                    request = req,
                    onDismiss = viewModel::dismissPasswordPrompt
                )
            }

            uiState.archiveTestResult?.let { res ->
                ArchiveTestResultDialog(
                    result = res,
                    onDismiss = viewModel::dismissArchiveTestResult
                )
            }
        }
    }
}
