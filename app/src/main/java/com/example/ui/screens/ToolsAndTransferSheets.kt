package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.FileSystemEngine
import com.example.engine.LanFileServer
import com.example.model.ApkInspectionInfo
import com.example.model.CleanerScanResult
import com.example.model.DuplicateGroup
import com.example.model.FileCategory
import com.example.model.FileItem
import com.example.model.LanServerState
import com.example.model.TrashItem
import com.example.ui.components.FileThumbnailBadge
import com.example.ui.theme.MonoSmallStyle
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkInspectorSheet(
    info: ApkInspectionInfo,
    onCopyText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val apkItem = remember(info.filePath, info.fileSize) {
                    FileItem(
                        path = info.filePath,
                        name = info.fileName,
                        isDirectory = false,
                        sizeBytes = info.fileSize,
                        lastModified = 0L,
                        extension = "apk",
                        category = FileCategory.APK,
                        supportsThumbnail = true
                    )
                }
                FileThumbnailBadge(item = apkItem, size = 50.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(info.appLabel, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(info.packageName, style = MonoSmallStyle, color = MaterialTheme.colorScheme.primary)
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ApkMetaRow("APK File", "${info.fileName} (${FileSystemEngine.formatBytes(info.fileSize)})")
                    ApkMetaRow("Version", "${info.versionName} (code ${info.versionCode})")
                    ApkMetaRow("SDK Targets", "minSdk ${info.minSdk} · targetSdk ${info.targetSdk}")
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Signing Certificate (SHA-256)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(info.signingSha256, style = MonoSmallStyle)
                    }
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(info.signingSha256))
                            onCopyText("Copied APK signing fingerprint")
                        }
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy fingerprint", modifier = Modifier.size(18.dp))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Requested Permissions (${info.permissions.size})", style = MaterialTheme.typography.titleSmall)
            }

            if (info.permissions.isEmpty()) {
                Text(
                    text = "No permissions declared in this APK manifest.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        info.permissions.forEach { perm ->
                            Text(
                                text = "• ${perm.removePrefix("android.permission.")}",
                                style = MonoSmallStyle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkMetaRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MonoSmallStyle, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashManagerScreen(
    items: List<TrashItem>,
    onRestore: (TrashItem) -> Unit,
    onDeletePermanently: (TrashItem) -> Unit,
    onEmptyTrash: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val totalTrashBytes = remember(items) { items.sumOf { it.sizeBytes } }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("trash_close_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Recycle Bin", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${items.size} item(s) · ${FileSystemEngine.formatBytes(totalTrashBytes)}",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        TextButton(
                            onClick = onEmptyTrash,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("empty_trash_button")
                        ) {
                            Text("Empty Bin")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (items.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text("Recycle Bin is empty", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Deleted files appear here for safe 1-tap restore whenever Recycle Bin is enabled in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                items(items, key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val trashFileItem = remember(item.id, item.trashedFilePath) {
                                    val trashedFile = File(item.trashedFilePath)
                                    val origExt = item.originalName.substringAfterLast('.', "").lowercase()
                                        .takeIf { item.originalName.contains('.') }.orEmpty()
                                    val cat = if (item.isDirectory) FileCategory.FOLDER
                                    else FileSystemEngine.classifyFile(File(item.originalName))
                                    val canThumb = !item.isDirectory && (
                                        (cat == FileCategory.IMAGE && origExt != "svg") ||
                                            cat == FileCategory.VIDEO ||
                                            cat == FileCategory.AUDIO ||
                                            cat == FileCategory.APK ||
                                            origExt == "pdf"
                                        )
                                    FileItem(
                                        path = trashedFile.absolutePath,
                                        name = item.originalName,
                                        isDirectory = item.isDirectory,
                                        sizeBytes = item.sizeBytes,
                                        lastModified = item.deletedAtMillis,
                                        extension = origExt,
                                        category = cat,
                                        supportsThumbnail = canThumb
                                    )
                                }
                                FileThumbnailBadge(item = trashFileItem, size = 42.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.originalName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${FileSystemEngine.formatBytes(item.sizeBytes)} · Deleted ${FileSystemEngine.formatTimestamp(item.deletedAtMillis)}",
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = item.originalPath,
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.outline,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onRestore(item) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("restore_trash_${item.id}")
                                ) {
                                    Icon(Icons.Filled.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Restore")
                                }
                                OutlinedButton(
                                    onClick = { onDeletePermanently(item) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Erase")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanerScreen(
    result: CleanerScanResult?,
    isScanning: Boolean,
    onRescan: () -> Unit,
    onCleanDuplicateGroup: (DuplicateGroup) -> Unit,
    onCleanEmptyFolders: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("cleaner_close_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Duplicate & Junk Cleaner", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = result?.scannedRootLabel ?: "SHA-256 exact match scan",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRescan, modifier = Modifier.testTag("cleaner_rescan_button")) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Rescan duplicates")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (isScanning) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(14.dp))
                    Text("Scanning file sizes & SHA-256 digests…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            val scan = result
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.CleaningServices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${FileSystemEngine.formatBytes(scan?.totalReclaimableBytes ?: 0L)} reclaimable",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "${scan?.totalDuplicateCopies ?: 0} duplicate copies · ${scan?.emptyFolders?.size ?: 0} empty folders",
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Empty Folders Section
                val emptyDirs = scan?.emptyFolders.orEmpty()
                if (emptyDirs.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Empty Folders (${emptyDirs.size})", style = MaterialTheme.typography.titleMedium)
                            Button(
                                onClick = onCleanEmptyFolders,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("clean_empty_folders_button")
                            ) {
                                Icon(Icons.Filled.FolderOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Remove All")
                            }
                        }
                    }
                    items(emptyDirs.take(15), key = { it.path }) { folder ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = folder.path,
                                style = MonoSmallStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // Duplicate Groups Section
                val groups = scan?.duplicateGroups.orEmpty()
                item {
                    Text("Exact Duplicate Files (${groups.size} groups)", style = MaterialTheme.typography.titleMedium)
                }
                if (groups.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No exact duplicate files found in ${scan?.scannedRootLabel ?: "storage"}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(groups, key = { it.sha256 }) { group ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    group.files.firstOrNull()?.let { sample ->
                                        FileThumbnailBadge(item = sample, size = 42.dp)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${group.files.size} identical copies · ${FileSystemEngine.formatBytes(group.sizeBytes)} each",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "Save ${FileSystemEngine.formatBytes(group.reclaimableBytes)}",
                                            style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Text(
                                    text = "SHA-256: ${group.sha256.take(16)}…",
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                group.files.forEachIndexed { idx, f ->
                                    Text(
                                        text = "${if (idx == 0) "[KEEP] " else "[DUP]  "}${f.name} (${f.file.parentFile?.name ?: ""})",
                                        style = MonoSmallStyle,
                                        color = if (idx == 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = { onCleanDuplicateGroup(group) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Keep Original & Clean ${group.files.size - 1} Duplicate(s)")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanTransferScreen(
    serverState: LanServerState,
    currentFolderName: String,
    onToggleServer: () -> Unit,
    onShareCurrentFolder: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val clipboard = LocalClipboardManager.current
    val qrMatrix = remember(serverState.url) {
        if (serverState.isRunning && serverState.url.isNotBlank()) {
            LanFileServer.generateQrMatrix(serverState.url)
        } else null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("lan_transfer_close")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Local Wi-Fi Transfer", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = if (serverState.isRunning) "HTTP Server Active · Port ${serverState.port}" else "LAN-only · Zero cloud servers",
                            style = MonoSmallStyle,
                            color = if (serverState.isRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (serverState.isRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Wifi,
                        contentDescription = null,
                        tint = if (serverState.isRunning) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = if (serverState.isRunning) "Ready on your local Wi-Fi" else "Transfer files to any PC or phone",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Open the URL below in any browser on the same Wi-Fi network to download or upload files directly into '$currentFolderName'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (serverState.isRunning && serverState.url.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = serverState.url,
                                    style = MonoSmallStyle.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(serverState.url))
                                        onCopyUrl(serverState.url)
                                    },
                                    modifier = Modifier.testTag("copy_lan_url_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy server URL", modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        if (qrMatrix != null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White,
                                shadowElevation = 4.dp,
                                modifier = Modifier.size(210.dp)
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(14.dp)
                                ) {
                                    val cell = minOf(size.width, size.height) / qrMatrix.size.toFloat()
                                    for (y in 0 until qrMatrix.size) {
                                        for (x in 0 until qrMatrix.size) {
                                            if (qrMatrix.bits[y * qrMatrix.size + x]) {
                                                drawRect(
                                                    color = Color.Black,
                                                    topLeft = Offset(x * cell, y * cell),
                                                    size = Size(cell + 0.5f, cell + 0.5f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onToggleServer,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (serverState.isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("toggle_lan_server_button")
                        ) {
                            Text(if (serverState.isRunning) "Stop Server" else "Start Wi-Fi Server")
                        }
                        if (serverState.isRunning) {
                            OutlinedButton(
                                onClick = onShareCurrentFolder,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Share Current")
                            }
                        }
                    }
                }
            }

            if (serverState.recentLogs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Live Transfer Log", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        serverState.recentLogs.forEach { log ->
                            Text(log, style = MonoSmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
