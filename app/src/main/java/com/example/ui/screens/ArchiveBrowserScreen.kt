package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.FileSystemEngine
import com.example.model.ArchiveEntryItem
import com.example.model.FileCategory
import com.example.ui.components.ArchiveFormatPill
import com.example.ui.components.FileTypeBadge
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.ArchiveBrowserState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ArchiveBrowserScreen(
    browser: ArchiveBrowserState,
    clipboardCount: Int,
    onNavigateUpInside: () -> Boolean,
    onNavigateInside: (String) -> Unit,
    onToggleEntrySelection: (String) -> Unit,
    onPreviewEntry: (ArchiveEntryItem) -> Unit,
    onExtractSelectedOrAll: () -> Unit,
    onPasteIntoZip: () -> Unit,
    onDeleteSelectedFromZip: () -> Unit,
    onTestIntegrity: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler {
        if (!onNavigateUpInside()) {
            onClose()
        }
    }

    val totalUncompressed = browser.allEntries.sumOf { it.uncompressedSize }
    val totalCompressed = browser.archiveFile.length()

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (!onNavigateUpInside()) onClose()
                        },
                        modifier = Modifier.testTag("archive_browser_back")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = browser.archiveFile.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(8.dp))
                            ArchiveFormatPill(browser.format)
                        }
                        Text(
                            text = if (browser.currentInternalPath.isEmpty()) "/"
                            else "/${browser.currentInternalPath}",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onTestIntegrity,
                        modifier = Modifier.testTag("archive_browser_test")
                    ) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = "Test archive integrity")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onExtractSelectedOrAll,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("archive_extract_button")
                    ) {
                        Icon(Icons.Filled.Unarchive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (browser.selectedEntryPaths.isEmpty()) "Extract All"
                            else "Extract (${browser.selectedEntryPaths.size})"
                        )
                    }
                    if (browser.canMutateZip && clipboardCount > 0 && browser.selectedEntryPaths.isEmpty()) {
                        OutlinedButton(
                            onClick = onPasteIntoZip,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("archive_paste_into_zip_button")
                        ) {
                            Text("Add ($clipboardCount)")
                        }
                    }
                    if (browser.canMutateZip && browser.selectedEntryPaths.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onDeleteSelectedFromZip,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("archive_delete_entries_button")
                        ) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Remove", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Summary strip
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${browser.allEntries.size} entries",
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Packed ${FileSystemEngine.formatBytes(totalCompressed)} → ${FileSystemEngine.formatBytes(totalUncompressed)}",
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (browser.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (browser.visibleEntries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No entries in this folder",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(browser.visibleEntries, key = { it.entryPath }) { entry ->
                        val selected = entry.entryPath in browser.selectedEntryPaths
                        val cat = if (entry.isDirectory) FileCategory.FOLDER
                        else FileSystemEngine.classifyFile(File(entry.name))

                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (browser.selectedEntryPaths.isNotEmpty()) {
                                            onToggleEntrySelection(entry.entryPath)
                                        } else if (entry.isDirectory) {
                                            onNavigateInside(entry.entryPath)
                                        } else {
                                            onPreviewEntry(entry)
                                        }
                                    },
                                    onLongClick = { onToggleEntrySelection(entry.entryPath) }
                                )
                                .testTag("archive_entry_${entry.name}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FileTypeBadge(category = cat, selected = selected, size = 40.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = entry.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (entry.isEncrypted) {
                                            Spacer(Modifier.width(6.dp))
                                            Icon(
                                                Icons.Filled.Lock,
                                                contentDescription = "Encrypted entry",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    val meta = if (entry.isDirectory) {
                                        "Folder inside archive"
                                    } else {
                                        val ratio = if (entry.compressionRatioPercent > 0) " · -${entry.compressionRatioPercent}%" else ""
                                        "${FileSystemEngine.formatBytes(entry.uncompressedSize)}$ratio"
                                    }
                                    Text(
                                        text = meta,
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 70.dp, end = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                    }
                }
            }
        }
    }
}
