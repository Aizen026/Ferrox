package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.engine.FileSystemEngine
import com.example.engine.FileThumbnailEngine
import com.example.model.ArchiveFormat
import com.example.model.BrowserTab
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.RowDensity
import com.example.model.ViewMode
import com.example.ui.components.ArchiveFormatPill
import com.example.ui.components.BreadcrumbPathBar
import com.example.ui.components.BrowserTabStrip
import com.example.ui.components.ClipboardPastePill
import com.example.ui.components.ConcurrentTasksTray
import com.example.ui.components.FileThumbnailOrBadge
import com.example.ui.components.FileTypeBadge
import com.example.ui.components.PrebuiltFilePainters
import com.example.ui.components.SelectionActionDock
import com.example.ui.components.rememberPrebuiltFilePainters
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.FerroxUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val GridTileShape = RoundedCornerShape(16.dp)
private val GridThumbShape = RoundedCornerShape(10.dp)
private val SplitPaneShape = RoundedCornerShape(14.dp)
private val GridVideoPlayBg = Color(0xAA000000)
private val GridSelectionScrim = Color(0x88000000)
private val GridWhiteTint = ColorFilter.tint(Color.White)

@Immutable
private data class FileRowVisualTokens(
    val rowHeight: Dp,
    val badgeSize: Dp,
    val startPadding: Dp,
    val textStartPadding: Dp,
    val dividerStartPx: Float,
    val dividerEndPx: Float,
    val surfaceColor: Color,
    val selectedBgColor: Color,
    val primaryColor: Color,
    val dividerColor: Color,
    val titleStyle: TextStyle,
    val metaStyle: TextStyle,
    val thumbTargetPx: Int,
    val painters: PrebuiltFilePainters
)

@Immutable
private data class FileGridVisualTokens(
    val tileBg: Color,
    val selectedTileBg: Color,
    val borderColor: Color,
    val selectedBorderColor: Color,
    val primaryColor: Color,
    val titleStyle: TextStyle,
    val metaStyle: TextStyle,
    val thumbTargetPx: Int,
    val painters: PrebuiltFilePainters
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    uiState: FerroxUiState,
    onNavigateUpForTab: (String) -> Unit,
    onNavigateToForTab: (String, String) -> Unit,
    onSelectBrowserTab: (String) -> Unit,
    onAddBrowserTab: () -> Unit,
    onCloseBrowserTab: (String) -> Unit,
    onToggleSplitPane: () -> Unit,
    onFocusPane: (Int) -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchCategoryChange: (FileCategory?) -> Unit,
    onToggleViewMode: () -> Unit,
    onOpenSortSheet: () -> Unit,
    onOpenLanTransfer: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleSelectionMode: () -> Unit,
    onToggleItemSelection: (String, String) -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onBatchRenameSelected: () -> Unit,
    onItemClick: (FileItem, String) -> Unit,
    onItemMoreClick: (FileItem) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onImportFileClick: () -> Unit,
    onNewFolderClick: () -> Unit,
    onNewFileClick: () -> Unit,
    onCopySelected: () -> Unit,
    onCutSelected: () -> Unit,
    onCompressSelected: () -> Unit,
    onBatchExtractSelected: () -> Unit,
    onSendToOtherPane: () -> Unit,
    onDeleteSelected: () -> Unit,
    onShareSelected: () -> Unit,
    onPasteHere: () -> Unit,
    onClearClipboard: () -> Unit,
    onCancelTask: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showFabMenu by remember { mutableStateOf(false) }
    val focusedTab = uiState.focusedTab
    val hasArchivesSelected = remember(focusedTab.selectedPaths) {
        focusedTab.selectedPaths.any { ArchiveFormat.detect(it.substringAfterLast('/')) != null }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: switches cleanly between Selection Mode and Browse Mode
            if (uiState.isSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onClearSelection,
                            modifier = Modifier.testTag("close_selection_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Exit selection")
                        }
                    },
                    title = {
                        Text(
                            text = "${uiState.selectedPaths.size} selected",
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        if (uiState.selectedPaths.size >= 2) {
                            TextButton(
                                onClick = onBatchRenameSelected,
                                modifier = Modifier.testTag("batch_rename_button")
                            ) {
                                Text("Rename")
                            }
                        }
                        TextButton(
                            onClick = onInvertSelection,
                            modifier = Modifier.testTag("invert_selection_button")
                        ) {
                            Text("Invert")
                        }
                        TextButton(onClick = onSelectAll) {
                            Text("All")
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Ferrox",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "ARCHIVER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onOpenLanTransfer,
                            modifier = Modifier.testTag("top_lan_transfer_button")
                        ) {
                            Icon(
                                Icons.Filled.Wifi,
                                contentDescription = "Local Wi-Fi transfer",
                                tint = if (uiState.lanServerState.isRunning) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onToggleSearch(!uiState.isSearchActive) },
                            modifier = Modifier.testTag("search_toggle_button")
                        ) {
                            Icon(
                                if (uiState.isSearchActive) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = "Search files"
                            )
                        }
                        IconButton(
                            onClick = onToggleViewMode,
                            modifier = Modifier.testTag("view_mode_toggle_button")
                        ) {
                            Icon(
                                if (uiState.preferences.viewMode == ViewMode.LIST) Icons.Filled.GridView
                                else Icons.AutoMirrored.Filled.ViewList,
                                contentDescription = "Toggle grid or list view"
                            )
                        }
                        IconButton(
                            onClick = onOpenSortSheet,
                            modifier = Modifier.testTag("sort_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort options")
                        }
                        IconButton(
                            onClick = onToggleBookmark,
                            modifier = Modifier.testTag("bookmark_folder_button")
                        ) {
                            Icon(
                                if (uiState.isCurrentDirBookmarked) Icons.Filled.Bookmark
                                else Icons.Filled.BookmarkBorder,
                                contentDescription = "Bookmark current folder",
                                tint = if (uiState.isCurrentDirBookmarked) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onToggleSelectionMode,
                            modifier = Modifier.testTag("multi_select_button")
                        ) {
                            Icon(Icons.Filled.CheckBox, contentDescription = "Multi-select mode")
                        }
                    }
                )
            }

            // Multi-Tab & Split-Pane Workspace Strip
            BrowserTabStrip(
                tabs = uiState.browserTabs,
                primaryTabId = uiState.primaryTab.id,
                secondaryTabId = uiState.secondaryTab?.id,
                isSplitPane = uiState.isSplitPane,
                focusedPane = uiState.focusedPane,
                onSelectTab = onSelectBrowserTab,
                onAddTab = onAddBrowserTab,
                onCloseTab = onCloseBrowserTab,
                onToggleSplitPane = onToggleSplitPane
            )

            // Expandable Search Bar + Category Filters
            AnimatedVisibility(visible = uiState.isSearchActive) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search in ${uiState.currentDir.name}…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear query")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = uiState.searchCategoryFilter == null,
                            onClick = { onSearchCategoryChange(null) },
                            label = { Text("All") }
                        )
                        listOf(
                            FileCategory.ARCHIVE,
                            FileCategory.FOLDER,
                            FileCategory.CODE,
                            FileCategory.IMAGE,
                            FileCategory.DOCUMENT,
                            FileCategory.APK
                        ).forEach { cat ->
                            FilterChip(
                                selected = uiState.searchCategoryFilter == cat,
                                onClick = { onSearchCategoryChange(if (uiState.searchCategoryFilter == cat) null else cat) },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                }
            }

            // Quick Storage Roots strip (navigates the currently focused pane!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                uiState.quickRoots.forEach { root ->
                    val isCurrent = focusedTab.currentDirPath == root.path ||
                        focusedTab.currentDirPath.startsWith("${root.path}/")
                    FilterChip(
                        selected = isCurrent,
                        onClick = { onNavigateToForTab(root.path, focusedTab.id) },
                        label = { Text(root.label) },
                        modifier = Modifier.testTag("quick_root_${root.id}")
                    )
                }
            }

            // Non-blocking All Files Access banner if browsing without permission (hidden in split pane to keep vertical room)
            if (!uiState.hasAllFilesAccess && !uiState.isSplitPane) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "All Files Access optional",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Workspace works immediately. Allow access to browse /storage/emulated/0.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onRequestAllFilesAccess,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("grant_all_files_button")
                        ) {
                            Text("Allow")
                        }
                    }
                }
            }

            // Concurrent Background Tasks Tray
            ConcurrentTasksTray(
                tasks = uiState.activeTasks,
                onCancelTask = onCancelTask
            )

            // Single-Pane or Dual Split-Pane Browser Area
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val sideBySide = maxWidth >= 600.dp
                val secondaryTab = uiState.secondaryTab

                if (uiState.isSplitPane && secondaryTab != null) {
                    if (sideBySide) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BrowserPaneSurface(
                                paneIndex = 0,
                                tab = uiState.primaryTab,
                                isFocused = uiState.focusedPane == 0,
                                isSplitMode = true,
                                viewMode = uiState.preferences.viewMode,
                                rowDensity = uiState.preferences.rowDensity,
                                onFocus = { onFocusPane(0) },
                                onNavigateUp = { onFocusPane(0); onNavigateUpForTab(uiState.primaryTab.id) },
                                onNavigateTo = { path -> onFocusPane(0); onNavigateToForTab(path, uiState.primaryTab.id) },
                                onToggleItemSelection = { p -> onFocusPane(0); onToggleItemSelection(p, uiState.primaryTab.id) },
                                onItemClick = { item -> onFocusPane(0); onItemClick(item, uiState.primaryTab.id) },
                                onItemMoreClick = { item -> onFocusPane(0); onItemMoreClick(item) },
                                onNewFolderClick = { onFocusPane(0); onNewFolderClick() },
                                onNewFileClick = { onFocusPane(0); onNewFileClick() },
                                onImportFileClick = { onFocusPane(0); onImportFileClick() },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            BrowserPaneSurface(
                                paneIndex = 1,
                                tab = secondaryTab,
                                isFocused = uiState.focusedPane == 1,
                                isSplitMode = true,
                                viewMode = uiState.preferences.viewMode,
                                rowDensity = uiState.preferences.rowDensity,
                                onFocus = { onFocusPane(1) },
                                onNavigateUp = { onFocusPane(1); onNavigateUpForTab(secondaryTab.id) },
                                onNavigateTo = { path -> onFocusPane(1); onNavigateToForTab(path, secondaryTab.id) },
                                onToggleItemSelection = { p -> onFocusPane(1); onToggleItemSelection(p, secondaryTab.id) },
                                onItemClick = { item -> onFocusPane(1); onItemClick(item, secondaryTab.id) },
                                onItemMoreClick = { item -> onFocusPane(1); onItemMoreClick(item) },
                                onNewFolderClick = { onFocusPane(1); onNewFolderClick() },
                                onNewFileClick = { onFocusPane(1); onNewFileClick() },
                                onImportFileClick = { onFocusPane(1); onImportFileClick() },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BrowserPaneSurface(
                                paneIndex = 0,
                                tab = uiState.primaryTab,
                                isFocused = uiState.focusedPane == 0,
                                isSplitMode = true,
                                viewMode = uiState.preferences.viewMode,
                                rowDensity = uiState.preferences.rowDensity,
                                onFocus = { onFocusPane(0) },
                                onNavigateUp = { onFocusPane(0); onNavigateUpForTab(uiState.primaryTab.id) },
                                onNavigateTo = { path -> onFocusPane(0); onNavigateToForTab(path, uiState.primaryTab.id) },
                                onToggleItemSelection = { p -> onFocusPane(0); onToggleItemSelection(p, uiState.primaryTab.id) },
                                onItemClick = { item -> onFocusPane(0); onItemClick(item, uiState.primaryTab.id) },
                                onItemMoreClick = { item -> onFocusPane(0); onItemMoreClick(item) },
                                onNewFolderClick = { onFocusPane(0); onNewFolderClick() },
                                onNewFileClick = { onFocusPane(0); onNewFileClick() },
                                onImportFileClick = { onFocusPane(0); onImportFileClick() },
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                            BrowserPaneSurface(
                                paneIndex = 1,
                                tab = secondaryTab,
                                isFocused = uiState.focusedPane == 1,
                                isSplitMode = true,
                                viewMode = uiState.preferences.viewMode,
                                rowDensity = uiState.preferences.rowDensity,
                                onFocus = { onFocusPane(1) },
                                onNavigateUp = { onFocusPane(1); onNavigateUpForTab(secondaryTab.id) },
                                onNavigateTo = { path -> onFocusPane(1); onNavigateToForTab(path, secondaryTab.id) },
                                onToggleItemSelection = { p -> onFocusPane(1); onToggleItemSelection(p, secondaryTab.id) },
                                onItemClick = { item -> onFocusPane(1); onItemClick(item, secondaryTab.id) },
                                onItemMoreClick = { item -> onFocusPane(1); onItemMoreClick(item) },
                                onNewFolderClick = { onFocusPane(1); onNewFolderClick() },
                                onNewFileClick = { onFocusPane(1); onNewFileClick() },
                                onImportFileClick = { onFocusPane(1); onImportFileClick() },
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                        }
                    }
                } else {
                    BrowserPaneSurface(
                        paneIndex = 0,
                        tab = uiState.primaryTab,
                        isFocused = true,
                        isSplitMode = false,
                        viewMode = uiState.preferences.viewMode,
                        rowDensity = uiState.preferences.rowDensity,
                        onFocus = {},
                        onNavigateUp = { onNavigateUpForTab(uiState.primaryTab.id) },
                        onNavigateTo = { path -> onNavigateToForTab(path, uiState.primaryTab.id) },
                        onToggleItemSelection = { p -> onToggleItemSelection(p, uiState.primaryTab.id) },
                        onItemClick = { item -> onItemClick(item, uiState.primaryTab.id) },
                        onItemMoreClick = onItemMoreClick,
                        onNewFolderClick = onNewFolderClick,
                        onNewFileClick = onNewFileClick,
                        onImportFileClick = onImportFileClick,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Bottom floating overlays: Selection Dock & Clipboard Paste Pill
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            ClipboardPastePill(
                clipboard = uiState.clipboard,
                onPasteHere = onPasteHere,
                onClear = onClearClipboard
            )
            SelectionActionDock(
                selectedCount = uiState.selectedPaths.size,
                hasArchivesSelected = hasArchivesSelected,
                isSplitPane = uiState.isSplitPane,
                onCopy = onCopySelected,
                onCut = onCutSelected,
                onCompress = onCompressSelected,
                onBatchExtract = onBatchExtractSelected,
                onSendToOtherPane = onSendToOtherPane,
                onDelete = onDeleteSelected,
                onShare = onShareSelected,
                onSelectAll = onSelectAll
            )
        }

        // Create / Import FAB when not in selection mode
        if (!uiState.isSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = if (uiState.clipboard.isEmpty) 18.dp else 86.dp)
            ) {
                FloatingActionButton(
                    onClick = { showFabMenu = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("create_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Create folder, file, or import")
                }

                DropdownMenu(
                    expanded = showFabMenu,
                    onDismissRequest = { showFabMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("New folder") },
                        leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
                        onClick = { showFabMenu = false; onNewFolderClick() },
                        modifier = Modifier.testTag("fab_new_folder")
                    )
                    DropdownMenuItem(
                        text = { Text("New text / code file") },
                        leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                        onClick = { showFabMenu = false; onNewFileClick() },
                        modifier = Modifier.testTag("fab_new_file")
                    )
                    DropdownMenuItem(
                        text = { Text("Import file from device") },
                        leadingIcon = { Icon(Icons.Filled.FileOpen, contentDescription = null) },
                        onClick = { showFabMenu = false; onImportFileClick() },
                        modifier = Modifier.testTag("fab_import_file")
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowserPaneSurface(
    paneIndex: Int,
    tab: BrowserTab,
    isFocused: Boolean,
    isSplitMode: Boolean,
    viewMode: ViewMode,
    rowDensity: RowDensity,
    onFocus: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateTo: (String) -> Unit,
    onToggleItemSelection: (String) -> Unit,
    onItemClick: (FileItem) -> Unit,
    onItemMoreClick: (FileItem) -> Unit,
    onNewFolderClick: () -> Unit,
    onNewFileClick: () -> Unit,
    onImportFileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val displayedItems = if (tab.isSearchActive) tab.searchResults else tab.files
    val dirSummaryText = remember(displayedItems) {
        var folders = 0
        var files = 0
        var totalBytes = 0L
        for (i in displayedItems.indices) {
            val it = displayedItems[i]
            if (it.isDirectory) folders++ else {
                files++
                totalBytes += it.sizeBytes
            }
        }
        "$folders folder${if (folders == 1) "" else "s"} · $files file${if (files == 1) "" else "s"} · ${FileSystemEngine.formatBytes(totalBytes)}"
    }
    val compact = rowDensity == RowDensity.COMPACT || isSplitMode
    val canNavigateUp = tab.canNavigateUp
    val density = LocalDensity.current
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val prebuiltPainters = rememberPrebuiltFilePainters(
        onPrimaryColor = colorScheme.onPrimary,
        moreIconTint = colorScheme.onSurfaceVariant
    )

    val rowTokens = remember(compact, colorScheme, typography, density, prebuiltPainters) {
        val badgeSize = if (compact) 38.dp else 44.dp
        val startPad = if (compact) 12.dp else 16.dp
        val textStartPad = if (compact) 10.dp else 14.dp
        val divStartDp = if (compact) 60.dp else 74.dp
        val thumbPx = with(density) { badgeSize.roundToPx() }.coerceIn(72, 128)
        FileRowVisualTokens(
            rowHeight = if (compact) 54.dp else 66.dp,
            badgeSize = badgeSize,
            startPadding = startPad,
            textStartPadding = textStartPad,
            dividerStartPx = with(density) { divStartDp.toPx() },
            dividerEndPx = with(density) { 16.dp.toPx() },
            surfaceColor = colorScheme.surface,
            selectedBgColor = colorScheme.primaryContainer.copy(alpha = 0.32f),
            primaryColor = colorScheme.primary,
            dividerColor = colorScheme.outlineVariant.copy(alpha = 0.4f),
            titleStyle = (if (compact) typography.titleSmall else typography.titleMedium).copy(
                color = colorScheme.onSurface
            ),
            metaStyle = MonoSmallStyle.copy(color = colorScheme.onSurfaceVariant),
            thumbTargetPx = thumbPx,
            painters = prebuiltPainters
        )
    }

    val gridTokens = remember(colorScheme, typography, density, prebuiltPainters) {
        FileGridVisualTokens(
            tileBg = colorScheme.surfaceContainerLow,
            selectedTileBg = colorScheme.primaryContainer.copy(alpha = 0.45f),
            borderColor = colorScheme.outlineVariant.copy(alpha = 0.6f),
            selectedBorderColor = colorScheme.primary,
            primaryColor = colorScheme.primary,
            titleStyle = typography.titleSmall.copy(color = colorScheme.onSurface),
            metaStyle = MonoSmallStyle.copy(color = colorScheme.onSurfaceVariant),
            thumbTargetPx = with(density) { 112.dp.roundToPx() }.coerceIn(128, 220),
            painters = prebuiltPainters
        )
    }

    val onRowClick = remember(tab.id, tab.isSelectionMode, onToggleItemSelection, onItemClick) {
        { item: FileItem ->
            if (tab.isSelectionMode) onToggleItemSelection(item.path)
            else onItemClick(item)
        }
    }
    val onRowToggleSelect = remember(tab.id, onToggleItemSelection, haptics) {
        { item: FileItem ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onToggleItemSelection(item.path)
        }
    }
    val onRowMore = remember(tab.id, onItemMoreClick) {
        { item: FileItem -> onItemMoreClick(item) }
    }

    val containerModifier = if (isSplitMode) {
        modifier
            .clip(SplitPaneShape)
            .clickable(onClick = onFocus)
    } else {
        modifier
    }

    Surface(
        shape = if (isSplitMode) SplitPaneShape else RoundedCornerShape(0.dp),
        color = MaterialTheme.colorScheme.surface,
        border = if (isSplitMode) {
            BorderStroke(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            )
        } else null,
        modifier = containerModifier
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (isSplitMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isFocused) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        )
                        .clickable(onClick = onFocus)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "PANE ${paneIndex + 1} · ${tab.title}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isFocused) "ACTIVE" else "Tap to focus",
                        style = MonoSmallStyle,
                        color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    )
                }
            }

            BreadcrumbPathBar(
                currentPath = tab.currentDirPath,
                onNavigateToPath = onNavigateTo
            )

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    displayedItems.isEmpty() && (tab.isLoadingFiles || tab.isSearching) -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    displayedItems.isEmpty() -> {
                        EmptyFolderPlaceholder(
                            isSearch = tab.isSearchActive,
                            compact = isSplitMode,
                            onNewFolder = onNewFolderClick,
                            onNewFile = onNewFileClick,
                            onImportFile = onImportFileClick
                        )
                    }

                    viewMode == ViewMode.LIST || isSplitMode -> {
                        val listState = rememberLazyListState()
                        val isScrollingProvider = remember(listState) { { listState.isScrollInProgress } }
                        LaunchedEffect(tab.currentDirPath) {
                            listState.scrollToItem(0)
                        }
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = 2.dp, bottom = if (isSplitMode) 76.dp else 104.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (canNavigateUp && !tab.isSearchActive) {
                                item(key = "__parent_up_${tab.id}__", contentType = "parent_row") {
                                    ParentDirectoryRow(
                                        tokens = rowTokens,
                                        onClick = onNavigateUp
                                    )
                                }
                            }
                            items(
                                items = displayedItems,
                                key = { it.path },
                                contentType = {
                                    when {
                                        it.supportsThumbnail -> "thumb_row"
                                        it.archiveFormat != null -> "archive_row"
                                        else -> "file_row"
                                    }
                                }
                            ) { item ->
                                val selected = tab.selectedPaths.isNotEmpty() && item.path in tab.selectedPaths
                                FileListRow(
                                    item = item,
                                    selected = selected,
                                    compact = compact,
                                    tokens = rowTokens,
                                    isScrollingProvider = isScrollingProvider,
                                    onClick = onRowClick,
                                    onToggleSelect = onRowToggleSelect,
                                    onMoreClick = onRowMore
                                )
                            }
                            item(key = "__dir_summary_${tab.id}__", contentType = "summary_row") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    BasicText(
                                        text = dirSummaryText,
                                        style = rowTokens.metaStyle
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        val gridState = rememberLazyGridState()
                        val isGridScrollingProvider = remember(gridState) { { gridState.isScrollInProgress } }
                        LaunchedEffect(tab.currentDirPath) {
                            gridState.scrollToItem(0)
                        }
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 118.dp),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = displayedItems,
                                key = { it.path },
                                contentType = { if (it.supportsThumbnail) "thumb_grid" else "file_grid" }
                            ) { item ->
                                val selected = tab.selectedPaths.isNotEmpty() && item.path in tab.selectedPaths
                                FileGridTile(
                                    item = item,
                                    selected = selected,
                                    tokens = gridTokens,
                                    isScrollingProvider = isGridScrollingProvider,
                                    onClick = onRowClick,
                                    onToggleSelect = onRowToggleSelect,
                                    onMoreClick = onRowMore
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParentDirectoryRow(
    tokens: FileRowVisualTokens,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(tokens.rowHeight)
            .drawBehind {
                drawRect(tokens.surfaceColor)
                val y = size.height - 0.5f
                drawLine(
                    color = tokens.dividerColor,
                    start = Offset(tokens.dividerStartPx, y),
                    end = Offset(size.width - tokens.dividerEndPx, y),
                    strokeWidth = 1f
                )
            }
            .clickable(onClick = onClick)
            .padding(horizontal = tokens.startPadding)
            .testTag("parent_directory_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileTypeBadge(category = FileCategory.FOLDER, size = tokens.badgeSize)
        Column(modifier = Modifier.padding(start = tokens.textStartPadding)) {
            BasicText(
                text = "..",
                style = tokens.titleStyle,
                maxLines = 1
            )
            BasicText(
                text = "Parent directory",
                style = tokens.metaStyle,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    item: FileItem,
    selected: Boolean,
    compact: Boolean,
    tokens: FileRowVisualTokens,
    isScrollingProvider: () -> Boolean,
    onClick: (FileItem) -> Unit,
    onToggleSelect: (FileItem) -> Unit,
    onMoreClick: (FileItem) -> Unit
) {
    val bgColor = if (selected) tokens.selectedBgColor else tokens.surfaceColor

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(tokens.rowHeight)
            .drawBehind {
                drawRect(bgColor)
                val y = size.height - 0.5f
                drawLine(
                    color = tokens.dividerColor,
                    start = Offset(tokens.dividerStartPx, y),
                    end = Offset(size.width - tokens.dividerEndPx, y),
                    strokeWidth = 1f
                )
            }
            .combinedClickable(
                onClick = { onClick(item) },
                onLongClick = { onToggleSelect(item) }
            )
            .padding(start = tokens.startPadding, end = 4.dp)
            .testTag("file_row_${item.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileThumbnailOrBadge(
            item = item,
            selected = selected,
            size = tokens.badgeSize,
            targetPx = tokens.thumbTargetPx,
            primaryColor = tokens.primaryColor,
            painters = tokens.painters,
            isScrollingProvider = isScrollingProvider,
            modifier = Modifier.clickable(
                interactionSource = null,
                indication = null,
                onClick = { onToggleSelect(item) }
            )
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = tokens.textStartPadding, end = 4.dp)
        ) {
            val archiveFmt = item.archiveFormat
            if (archiveFmt == null) {
                BasicText(
                    text = item.name,
                    style = tokens.titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        text = item.name,
                        style = tokens.titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    ArchiveFormatPill(
                        format = archiveFmt,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
            BasicText(
                text = if (compact) item.formattedCompactMeta else item.formattedMeta,
                style = tokens.metaStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 48.dp)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClick = { onMoreClick(item) }
                )
                .testTag("file_more_${item.name}"),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = tokens.painters.morePainter,
                contentDescription = "Actions for ${item.name}",
                colorFilter = tokens.painters.moreTintFilter,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridTile(
    item: FileItem,
    selected: Boolean,
    tokens: FileGridVisualTokens,
    isScrollingProvider: () -> Boolean,
    onClick: (FileItem) -> Unit,
    onToggleSelect: (FileItem) -> Unit,
    onMoreClick: (FileItem) -> Unit
) {
    val bgColor = if (selected) tokens.selectedTileBg else tokens.tileBg
    val borderColor = if (selected) tokens.selectedBorderColor else tokens.borderColor

    val context = LocalContext.current
    val thumbKey = if (item.supportsThumbnail) {
        FileThumbnailEngine.cacheKey(item, tokens.thumbTargetPx)
    } else null
    var thumbBitmap by remember(thumbKey) {
        mutableStateOf(thumbKey?.let { FileThumbnailEngine.getCached(it) })
    }

    if (thumbKey != null && thumbBitmap == null && !FileThumbnailEngine.isKnownMissing(thumbKey)) {
        LaunchedEffect(thumbKey) {
            if (isScrollingProvider()) {
                snapshotFlow { isScrollingProvider() }.first { !it }
                delay(30)
            }
            val loaded = FileThumbnailEngine.loadThumbnail(context, item, tokens.thumbTargetPx)
            if (loaded != null) {
                thumbBitmap = loaded
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(152.dp)
            .clip(GridTileShape)
            .background(bgColor, GridTileShape)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, GridTileShape)
            .combinedClickable(
                onClick = { onClick(item) },
                onLongClick = { onToggleSelect(item) }
            )
            .padding(10.dp)
            .testTag("file_grid_${item.name}")
    ) {
        val loadedBmp = thumbBitmap
        if (loadedBmp != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .clip(GridThumbShape)
            ) {
                Image(
                    bitmap = loadedBmp,
                    contentDescription = null,
                    contentScale = if (item.category == FileCategory.APK) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                if (item.category == FileCategory.VIDEO && !selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(5.dp)
                            .size(20.dp)
                            .background(GridVideoPlayBg, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = tokens.painters.playPainter,
                            contentDescription = null,
                            colorFilter = GridWhiteTint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(GridSelectionScrim),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(tokens.primaryColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = tokens.painters.checkPainter,
                                contentDescription = null,
                                colorFilter = tokens.painters.onPrimaryFilter,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(28.dp)
                        .background(GridVideoPlayBg, CircleShape)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = { onMoreClick(item) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = tokens.painters.morePainter,
                        contentDescription = "Options for ${item.name}",
                        colorFilter = GridWhiteTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            val catOrd = item.category.ordinal
            val badgeBg = if (selected) tokens.primaryColor else tokens.painters.categoryBgColors[catOrd]
            val badgePainter = if (selected) tokens.painters.checkPainter else tokens.painters.categoryPainters[catOrd]
            val badgeTint = if (selected) tokens.painters.onPrimaryFilter else tokens.painters.categoryTintFilters[catOrd]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(GridThumbShape)
                        .background(badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = badgePainter,
                        contentDescription = null,
                        colorFilter = badgeTint,
                        modifier = Modifier.size(23.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = { onMoreClick(item) }
                        ),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Image(
                        painter = tokens.painters.morePainter,
                        contentDescription = "Options for ${item.name}",
                        colorFilter = tokens.painters.moreTintFilter,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        BasicText(
            text = item.name,
            style = tokens.titleStyle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(top = 6.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item.archiveFormat?.let { ArchiveFormatPill(it) }
            BasicText(
                text = item.formattedSize,
                style = tokens.metaStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EmptyFolderPlaceholder(
    isSearch: Boolean,
    compact: Boolean,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onImportFile: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(if (compact) 16.dp else 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(if (compact) 48.dp else 68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isSearch) Icons.Filled.Search else Icons.Filled.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(if (compact) 24.dp else 32.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (isSearch) "No matching files" else "This folder is empty",
            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        if (!compact) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isSearch) "Try another keyword or clear the file type filter."
                else "Create a folder or file, or import documents to pack ZIP, 7Z, or TAR.ZST archives.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!isSearch && !compact) {
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onNewFolder,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("empty_new_folder_button")
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Folder")
                }
                OutlinedButton(
                    onClick = onNewFile,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("empty_new_file_button")
                ) {
                    Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("File")
                }
                OutlinedButton(
                    onClick = onImportFile,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("empty_import_button")
                ) {
                    Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import")
                }
            }
        }
    }
}
