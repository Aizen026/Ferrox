package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.FileSystemEngine
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.ViewMode
import com.example.ui.components.ActiveOperationBanner
import com.example.ui.components.ArchiveFormatPill
import com.example.ui.components.BreadcrumbPathBar
import com.example.ui.components.ClipboardPastePill
import com.example.ui.components.FileTypeBadge
import com.example.ui.components.SelectionActionDock
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.FerroxUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FileBrowserScreen(
    uiState: FerroxUiState,
    canNavigateUp: Boolean,
    onNavigateUp: () -> Unit,
    onNavigateTo: (String) -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchCategoryChange: (FileCategory?) -> Unit,
    onToggleViewMode: () -> Unit,
    onOpenSortSheet: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleSelectionMode: () -> Unit,
    onToggleItemSelection: (String) -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onBatchRenameSelected: () -> Unit,
    onItemClick: (FileItem) -> Unit,
    onItemMoreClick: (FileItem) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onImportFileClick: () -> Unit,
    onNewFolderClick: () -> Unit,
    onNewFileClick: () -> Unit,
    onCopySelected: () -> Unit,
    onCutSelected: () -> Unit,
    onCompressSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onShareSelected: () -> Unit,
    onPasteHere: () -> Unit,
    onClearClipboard: () -> Unit,
    onCancelOperation: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFabMenu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val displayedItems = if (uiState.isSearchActive) uiState.searchResults else uiState.files
    val folderCount = remember(displayedItems) { displayedItems.count { it.isDirectory } }
    val fileCount = remember(displayedItems) { displayedItems.count { !it.isDirectory } }
    val totalFileBytes = remember(displayedItems) { displayedItems.sumOf { it.sizeBytes } }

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
                            FileCategory.DOCUMENT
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

            // Quick Storage Roots strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                uiState.quickRoots.forEach { root ->
                    val isCurrent = uiState.currentDirPath == root.path ||
                        uiState.currentDirPath.startsWith("${root.path}/")
                    FilterChip(
                        selected = isCurrent,
                        onClick = { onNavigateTo(root.path) },
                        label = { Text(root.label) },
                        modifier = Modifier.testTag("quick_root_${root.id}")
                    )
                }
            }

            // Breadcrumb navigation bar
            BreadcrumbPathBar(
                currentPath = uiState.currentDirPath,
                onNavigateToPath = onNavigateTo
            )

            // Non-blocking All Files Access banner if browsing without permission
            if (!uiState.hasAllFilesAccess) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "All Files Access optional",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Workspace works immediately. Grant access to browse /storage/emulated/0.",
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

            // Active operation progress bar
            ActiveOperationBanner(
                progress = uiState.operationProgress,
                onCancel = onCancelOperation
            )

            // File listing
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoadingFiles || uiState.isSearching -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    displayedItems.isEmpty() -> {
                        EmptyFolderPlaceholder(
                            isSearch = uiState.isSearchActive,
                            onNewFolder = onNewFolderClick,
                            onNewFile = onNewFileClick,
                            onImportFile = onImportFileClick
                        )
                    }

                    uiState.preferences.viewMode == ViewMode.LIST -> {
                        LazyColumn(
                            contentPadding = PaddingValues(top = 4.dp, bottom = 104.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (canNavigateUp && !uiState.isSearchActive) {
                                item(key = "__parent_up__") {
                                    ParentDirectoryRow(onClick = onNavigateUp)
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    )
                                }
                            }
                            items(displayedItems, key = { it.path }) { item ->
                                val selected = item.path in uiState.selectedPaths
                                FileListRow(
                                    item = item,
                                    selected = selected,
                                    onClick = {
                                        if (uiState.isSelectionMode) onToggleItemSelection(item.path)
                                        else onItemClick(item)
                                    },
                                    onIconClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onToggleItemSelection(item.path)
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onToggleItemSelection(item.path)
                                    },
                                    onMoreClick = { onItemMoreClick(item) }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                )
                            }
                            item(key = "__dir_summary_footer__") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$folderCount folder${if (folderCount == 1) "" else "s"} · $fileCount file${if (fileCount == 1) "" else "s"} · ${FileSystemEngine.formatBytes(totalFileBytes)}",
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 118.dp),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(displayedItems, key = { it.path }) { item ->
                                val selected = item.path in uiState.selectedPaths
                                FileGridTile(
                                    item = item,
                                    selected = selected,
                                    onClick = {
                                        if (uiState.isSelectionMode) onToggleItemSelection(item.path)
                                        else onItemClick(item)
                                    },
                                    onLongClick = { onToggleItemSelection(item.path) },
                                    onMoreClick = { onItemMoreClick(item) }
                                )
                            }
                        }
                    }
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
                onCopy = onCopySelected,
                onCut = onCutSelected,
                onCompress = onCompressSelected,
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
private fun ParentDirectoryRow(onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick)
            .testTag("parent_directory_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileTypeBadge(category = FileCategory.FOLDER, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "..",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Parent directory",
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    item: FileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onIconClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("file_row_${item.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Iconic ZArchiver gesture: tap the left icon badge to toggle selection immediately
            FileTypeBadge(
                category = item.category,
                selected = selected,
                size = 44.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(13.dp))
                    .combinedClickable(onClick = onIconClick, onLongClick = onLongClick)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    item.archiveFormat?.let { fmt ->
                        Spacer(Modifier.width(8.dp))
                        ArchiveFormatPill(fmt)
                    }
                }
                Spacer(Modifier.height(3.dp))
                val sizeOrCount = if (item.isDirectory) {
                    if (item.childCount >= 0) "${item.childCount} item${if (item.childCount == 1) "" else "s"}"
                    else "Folder"
                } else {
                    FileSystemEngine.formatBytes(item.sizeBytes)
                }
                Text(
                    text = "$sizeOrCount · ${FileSystemEngine.formatTimestamp(item.lastModified)} · ${item.permissions}",
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.testTag("file_more_${item.name}")
            ) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = "Actions for ${item.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridTile(
    item: FileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("file_grid_${item.name}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                FileTypeBadge(category = item.category, selected = selected, size = 42.dp)
                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "Options for ${item.name}",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item.archiveFormat?.let { ArchiveFormatPill(it) }
                Text(
                    text = if (item.isDirectory) {
                        if (item.childCount >= 0) "${item.childCount} items" else "Folder"
                    } else FileSystemEngine.formatBytes(item.sizeBytes),
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EmptyFolderPlaceholder(
    isSearch: Boolean,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onImportFile: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isSearch) Icons.Filled.Search else Icons.Filled.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (isSearch) "No matching files" else "This folder is empty",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (isSearch) "Try another keyword or clear the file type filter."
            else "Create a folder or file, or import documents to test ZIP / TAR / TAR.GZ archiving.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!isSearch) {
            Spacer(Modifier.height(20.dp))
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
