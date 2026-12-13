package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.FileSystemEngine
import com.example.model.ArchiveFormat
import com.example.model.ArchiveTestResult
import com.example.model.CompressionLevel
import com.example.model.CreateArchiveConfig
import com.example.model.EncryptionMode
import com.example.model.FileItem
import com.example.model.SortField
import com.example.model.SortOrder
import com.example.model.SplitVolumeOption
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.PasswordPromptRequest
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveActionsSheet(
    item: FileItem,
    isSplitPane: Boolean = false,
    onDismiss: () -> Unit,
    onViewArchive: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractSubfolder: () -> Unit,
    onExtractOtherPane: () -> Unit = {},
    onExtractCustom: () -> Unit,
    onConvertArchive: () -> Unit = {},
    onInspectApk: () -> Unit = {},
    onTestIntegrity: () -> Unit,
    onProperties: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FileTypeBadge(category = item.category, size = 46.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        item.archiveFormat?.let { ArchiveFormatPill(it) }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = FileSystemEngine.formatBytes(item.sizeBytes),
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))

            if (item.isApk) {
                SheetActionRow(
                    icon = Icons.Filled.Android,
                    title = "Inspect APK package",
                    subtitle = "View package ID, SDK targets, permissions & SHA-256 signature",
                    accent = MaterialTheme.colorScheme.secondary,
                    tag = "sheet_inspect_apk",
                    onClick = { onDismiss(); onInspectApk() }
                )
            }
            SheetActionRow(
                icon = Icons.Filled.FolderZip,
                title = "View archive",
                subtitle = "Browse files inside without extracting",
                accent = MaterialTheme.colorScheme.primary,
                tag = "sheet_view_archive",
                onClick = { onDismiss(); onViewArchive() }
            )
            SheetActionRow(
                icon = Icons.Filled.Unarchive,
                title = "Extract here",
                subtitle = "Unpack directly into current folder",
                tag = "sheet_extract_here",
                onClick = { onDismiss(); onExtractHere() }
            )
            val subfolderName = item.name.removeSuffix(".tar.gz").removeSuffix(".tar.zst")
                .removeSuffix(".tgz").removeSuffix(".tzst")
                .substringBeforeLast('.').ifBlank { "extracted" }
            SheetActionRow(
                icon = Icons.Filled.FolderOpen,
                title = "Extract to $subfolderName/",
                subtitle = "Create a clean subfolder for extracted files",
                tag = "sheet_extract_subfolder",
                onClick = { onDismiss(); onExtractSubfolder() }
            )
            if (isSplitPane) {
                SheetActionRow(
                    icon = Icons.Filled.DriveFileMove,
                    title = "Extract to other pane",
                    subtitle = "Unpack directly into the opposite split pane",
                    accent = MaterialTheme.colorScheme.secondary,
                    tag = "sheet_extract_other_pane",
                    onClick = { onDismiss(); onExtractOtherPane() }
                )
            }
            SheetActionRow(
                icon = Icons.Filled.Folder,
                title = "Extract to…",
                subtitle = "Pick any destination directory",
                tag = "sheet_extract_custom",
                onClick = { onDismiss(); onExtractCustom() }
            )
            SheetActionRow(
                icon = Icons.Filled.SwapHoriz,
                title = "Convert archive format…",
                subtitle = "Re-pack into ZIP, 7Z, TAR.ZST, TAR.GZ, or TAR.XZ",
                tag = "sheet_convert_archive",
                onClick = { onDismiss(); onConvertArchive() }
            )
            SheetActionRow(
                icon = Icons.Filled.VerifiedUser,
                title = "Test integrity",
                subtitle = "Verify CRC32 checksums and stream health",
                tag = "sheet_test_archive",
                onClick = { onDismiss(); onTestIntegrity() }
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MiniActionPill(Icons.Filled.Info, "Hashes", "sheet_archive_info") {
                    onDismiss(); onProperties()
                }
                MiniActionPill(Icons.Filled.DriveFileRenameOutline, "Rename", "sheet_archive_rename") {
                    onDismiss(); onRename()
                }
                MiniActionPill(Icons.Filled.Share, "Share", "sheet_archive_share") {
                    onDismiss(); onShare()
                }
                MiniActionPill(
                    Icons.Filled.DeleteOutline,
                    "Delete",
                    "sheet_archive_delete",
                    color = MaterialTheme.colorScheme.error
                ) {
                    onDismiss(); onDelete()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionsSheet(
    item: FileItem,
    onDismiss: () -> Unit,
    onOpenInternal: () -> Unit,
    onOpenExternal: () -> Unit,
    onInspectHex: () -> Unit,
    onCompress: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FileTypeBadge(category = item.category, size = 44.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(item.formattedSize.ifEmpty {
                                if (item.isDirectory) "Folder" else FileSystemEngine.formatBytes(item.sizeBytes)
                            })
                            if (item.permissions.isNotEmpty()) {
                                append(" · ")
                                append(item.permissions)
                            }
                        },
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(6.dp))

            if (!item.isDirectory) {
                SheetActionRow(
                    icon = Icons.Filled.Visibility,
                    title = "Open in Ferrox Viewer",
                    subtitle = "Built-in text/code editor or image preview",
                    accent = MaterialTheme.colorScheme.primary,
                    tag = "sheet_open_internal",
                    onClick = { onDismiss(); onOpenInternal() }
                )
                SheetActionRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    title = "Open with system app",
                    subtitle = "Launch via Android FileProvider",
                    tag = "sheet_open_external",
                    onClick = { onDismiss(); onOpenExternal() }
                )
                SheetActionRow(
                    icon = Icons.Filled.DataObject,
                    title = "Hex inspector",
                    subtitle = "Inspect raw file bytes & ASCII",
                    tag = "sheet_hex_inspector",
                    onClick = { onDismiss(); onInspectHex() }
                )
            }

            SheetActionRow(
                icon = Icons.Filled.Archive,
                title = "Compress to archive…",
                subtitle = "ZIP (AES-256), TAR, TAR.GZ, or GZIP",
                accent = MaterialTheme.colorScheme.primary,
                tag = "sheet_compress",
                onClick = { onDismiss(); onCompress() }
            )
            SheetActionRow(
                icon = Icons.Filled.Info,
                title = "Properties & checksums",
                subtitle = "CRC32, MD5, SHA-1, SHA-256 verification",
                tag = "sheet_properties",
                onClick = { onDismiss(); onProperties() }
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MiniActionPill(Icons.Filled.ContentCopy, "Copy", "sheet_copy") { onDismiss(); onCopy() }
                MiniActionPill(Icons.Filled.ContentCut, "Cut", "sheet_cut") { onDismiss(); onCut() }
                MiniActionPill(Icons.Filled.DriveFileRenameOutline, "Rename", "sheet_rename") { onDismiss(); onRename() }
                if (!item.isDirectory) {
                    MiniActionPill(Icons.Filled.Share, "Share", "sheet_share") { onDismiss(); onShare() }
                }
                MiniActionPill(
                    Icons.Filled.DeleteOutline,
                    "Delete",
                    "sheet_delete",
                    color = MaterialTheme.colorScheme.error
                ) { onDismiss(); onDelete() }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    accent: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = accent)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MiniActionPill(
    icon: ImageVector,
    label: String,
    tag: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateArchiveDialog(
    sourcePaths: List<String>,
    dialogTitle: String = "Create Archive",
    confirmLabel: String = "Compress",
    defaultFormat: ArchiveFormat = ArchiveFormat.ZIP,
    onDismiss: () -> Unit,
    onCreate: (CreateArchiveConfig) -> Unit
) {
    val defaultName = remember(sourcePaths) {
        if (sourcePaths.size == 1) {
            val f = File(sourcePaths.first())
            f.name
                .removeSuffix(".tar.gz")
                .removeSuffix(".tar.zst")
                .removeSuffix(".tar.bz2")
                .removeSuffix(".tar.xz")
                .substringBeforeLast('.')
                .ifBlank { f.name }
        } else {
            "archive_${sourcePaths.size}_items"
        }
    }
    var archiveName by remember { mutableStateOf(defaultName) }
    var format by remember { mutableStateOf(defaultFormat) }
    var compressionLevel by remember { mutableStateOf(CompressionLevel.NORMAL) }
    var encryptionMode by remember { mutableStateOf(EncryptionMode.NONE) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var splitOption by remember { mutableStateOf(SplitVolumeOption.NONE) }
    var deleteSource by remember { mutableStateOf(false) }

    val availableFormats = remember(sourcePaths) {
        val singleFile = sourcePaths.size == 1 && File(sourcePaths.first()).isFile && dialogTitle == "Create Archive"
        if (singleFile) listOf(
            ArchiveFormat.ZIP,
            ArchiveFormat.SEVEN_Z,
            ArchiveFormat.TAR_ZST,
            ArchiveFormat.TAR_GZ,
            ArchiveFormat.TAR_BZ2,
            ArchiveFormat.TAR_XZ,
            ArchiveFormat.TAR,
            ArchiveFormat.ZSTD,
            ArchiveFormat.GZIP,
            ArchiveFormat.BZIP2,
            ArchiveFormat.XZ
        ) else listOf(
            ArchiveFormat.ZIP,
            ArchiveFormat.SEVEN_Z,
            ArchiveFormat.TAR_ZST,
            ArchiveFormat.TAR_GZ,
            ArchiveFormat.TAR_BZ2,
            ArchiveFormat.TAR_XZ,
            ArchiveFormat.TAR
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(dialogTitle, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${sourcePaths.size} item(s) selected",
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = archiveName,
                    onValueChange = { archiveName = it },
                    label = { Text("Archive name") },
                    suffix = { Text(".${format.extension}", style = MonoSmallStyle) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archive_name_input")
                )

                Text("Format", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableFormats.forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt.label) },
                            modifier = Modifier.testTag("format_${fmt.name.lowercase()}")
                        )
                    }
                }

                if (format == ArchiveFormat.ZIP || format == ArchiveFormat.SEVEN_Z || format == ArchiveFormat.TAR_ZST || format == ArchiveFormat.ZSTD) {
                    Text("Compression level", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompressionLevel.entries.forEach { lvl ->
                            FilterChip(
                                selected = compressionLevel == lvl,
                                onClick = { compressionLevel = lvl },
                                label = { Text(lvl.label) }
                            )
                        }
                    }
                }

                if (format == ArchiveFormat.ZIP) {

                    Text("Encryption", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EncryptionMode.entries.forEach { enc ->
                            FilterChip(
                                selected = encryptionMode == enc,
                                onClick = { encryptionMode = enc },
                                label = { Text(enc.label) },
                                modifier = Modifier.testTag("enc_${enc.name.lowercase()}")
                            )
                        }
                    }

                    if (encryptionMode != EncryptionMode.NONE) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Archive password") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "Toggle password visibility"
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None
                            else PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("archive_password_input")
                        )
                    }

                    Text("Split into volumes", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SplitVolumeOption.entries.forEach { opt ->
                            FilterChip(
                                selected = splitOption == opt,
                                onClick = { splitOption = opt },
                                label = { Text(opt.label) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Delete source files", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Remove originals after successful compression",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = deleteSource,
                        onCheckedChange = { deleteSource = it }
                    )
                }
            }
        },
        confirmButton = {
            val passwordValid = encryptionMode == EncryptionMode.NONE || password.isNotEmpty()
            Button(
                enabled = archiveName.isNotBlank() && passwordValid,
                onClick = {
                    onCreate(
                        CreateArchiveConfig(
                            archiveName = archiveName.trim(),
                            format = format,
                            compressionLevel = compressionLevel,
                            encryptionMode = if (format == ArchiveFormat.ZIP) encryptionMode else EncryptionMode.NONE,
                            password = if (format == ArchiveFormat.ZIP) password else "",
                            splitOption = if (format == ArchiveFormat.ZIP) splitOption else SplitVolumeOption.NONE,
                            deleteSourceAfter = deleteSource
                        )
                    )
                },
                modifier = Modifier.testTag("confirm_create_archive_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun DirectoryPickerDialog(
    initialDir: File,
    title: String = "Choose Destination Folder",
    onDismiss: () -> Unit,
    onSelectDir: (File) -> Unit
) {
    var currentDir by remember { mutableStateOf(initialDir) }
    val subDirs = remember(currentDir) {
        currentDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") && it.canRead() }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val parent = currentDir.parentFile
                        if (parent != null && parent.canRead()) {
                            IconButton(
                                onClick = { currentDir = parent },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Parent folder")
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = currentDir.absolutePath,
                            style = MonoSmallStyle,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 280.dp)
                ) {
                    if (subDirs.isEmpty()) {
                        item {
                            Text(
                                text = "No subfolders here",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(subDirs, key = { it.absolutePath }) { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { currentDir = folder }
                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectDir(currentDir) },
                modifier = Modifier.testTag("confirm_destination_button")
            ) {
                Text("Extract Here")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SingleTextInputDialog(
    title: String,
    label: String,
    initialValue: String = "",
    confirmLabel: String = "Create",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("single_text_input")
            )
        },
        confirmButton = {
            Button(
                enabled = value.isNotBlank(),
                onClick = { onConfirm(value.trim()) },
                modifier = Modifier.testTag("single_text_confirm")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ConfirmDeleteDialog(
    itemCount: Int,
    firstItemName: String,
    useTrashBin: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Filled.DeleteOutline,
                contentDescription = null,
                tint = if (useTrashBin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                if (useTrashBin) {
                    "Move ${if (itemCount == 1) "'$firstItemName'" else "$itemCount items"} to Recycle Bin?"
                } else {
                    "Permanently delete ${if (itemCount == 1) "'$firstItemName'" else "$itemCount items"}?"
                }
            )
        },
        text = {
            Text(
                text = if (useTrashBin) {
                    "Items will be safely stored in Ferrox Recycle Bin and can be restored anytime from the Storage tab."
                } else {
                    "This permanently removes the selected files from device storage and cannot be undone."
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (useTrashBin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                ),
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text(if (useTrashBin) "Move to Bin" else "Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ArchivePasswordDialog(
    request: PasswordPromptRequest,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(request.title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!request.errorMessage.isNullOrBlank()) {
                    Text(
                        text = request.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_prompt_input")
                )
            }
        },
        confirmButton = {
            Button(
                enabled = password.isNotEmpty(),
                onClick = { request.onSubmit(password) },
                modifier = Modifier.testTag("password_prompt_submit")
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ArchiveTestResultDialog(
    result: ArchiveTestResult,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (result.passed) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = if (result.passed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = if (result.passed) "Archive Integrity Passed" else "Archive Integrity Failed",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = result.archiveName, style = MaterialTheme.typography.titleSmall)
                Text(text = result.message, style = MaterialTheme.typography.bodyMedium)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Format: ${result.format.label}", style = MonoSmallStyle)
                        Text("Entries verified: ${result.entriesVerified}", style = MonoSmallStyle)
                        Text(
                            "Uncompressed payload: ${FileSystemEngine.formatBytes(result.totalUncompressedBytes)}",
                            style = MonoSmallStyle
                        )
                        Text("Encrypted: ${if (result.isEncrypted) "Yes" else "No"}", style = MonoSmallStyle)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SortOptionsSheet(
    currentField: SortField,
    currentOrder: SortOrder,
    foldersFirst: Boolean,
    showHidden: Boolean,
    onSelectSort: (SortField, SortOrder) -> Unit,
    onToggleFoldersFirst: (Boolean) -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Sort & Display", style = MaterialTheme.typography.titleLarge)

            Text("Sort by", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SortField.entries.forEach { field ->
                    FilterChip(
                        selected = currentField == field,
                        onClick = { onSelectSort(field, currentOrder) },
                        label = { Text(field.label) },
                        modifier = Modifier.testTag("sort_field_${field.name.lowercase()}")
                    )
                }
            }

            Text("Order", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SortOrder.entries.forEach { order ->
                    OutlinedButton(
                        onClick = { onSelectSort(currentField, order) },
                        border = BorderStroke(
                            1.dp,
                            if (currentOrder == order) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = order.label,
                            fontWeight = if (currentOrder == order) FontWeight.Bold else FontWeight.Normal,
                            color = if (currentOrder == order) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Keep folders first", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = foldersFirst, onCheckedChange = onToggleFoldersFirst)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show hidden files (.dotfiles)", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = showHidden, onCheckedChange = onToggleHidden)
            }
        }
    }
}
