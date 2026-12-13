package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.engine.FileSystemEngine
import com.example.ui.components.FileTypeBadge
import com.example.ui.theme.MonoBodyStyle
import com.example.ui.theme.MonoSmallStyle
import com.example.viewmodel.FileViewerState
import com.example.viewmodel.PropertiesSheetState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileViewerOverlay(
    viewer: FileViewerState,
    onUpdateText: (String) -> Unit,
    onSaveText: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    when (viewer) {
        is FileViewerState.TextViewer -> {
            var wordWrap by remember { mutableStateOf(true) }
            var showLineNumbers by remember { mutableStateOf(true) }
            val lineCount = remember(viewer.content) {
                viewer.content.count { it == '\n' } + 1
            }

            Scaffold(
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.testTag("viewer_close_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close viewer")
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = viewer.title + if (viewer.isDirty) " •" else "",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${viewer.subtitle} · $lineCount lines" + if (viewer.isTruncated) " (truncated)" else "",
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showLineNumbers = !showLineNumbers },
                                modifier = Modifier.testTag("viewer_line_numbers_toggle")
                            ) {
                                Icon(
                                    Icons.Filled.FormatListNumbered,
                                    contentDescription = "Toggle line numbers",
                                    tint = if (showLineNumbers) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { wordWrap = !wordWrap },
                                modifier = Modifier.testTag("viewer_word_wrap_toggle")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.WrapText,
                                    contentDescription = "Toggle word wrap",
                                    tint = if (wordWrap) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (viewer.isEditable) {
                                IconButton(
                                    onClick = onSaveText,
                                    enabled = viewer.isDirty,
                                    modifier = Modifier.testTag("viewer_save_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Save,
                                        contentDescription = "Save file",
                                        tint = if (viewer.isDirty) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    )
                                }
                            }
                        }
                    )
                }
            ) { innerPadding ->
                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()
                val gutterText = remember(lineCount) {
                    (1..lineCount).joinToString("\n") { it.toString().padStart(3, ' ') }
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .verticalScroll(vScroll)
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    if (showLineNumbers) {
                        Text(
                            text = gutterText,
                            style = MonoBodyStyle,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                    val contentModifier = if (wordWrap) {
                        Modifier.weight(1f)
                    } else {
                        Modifier
                            .weight(1f)
                            .horizontalScroll(hScroll)
                    }
                    Box(modifier = contentModifier) {
                        if (viewer.isEditable) {
                            BasicTextField(
                                value = viewer.content,
                                onValueChange = onUpdateText,
                                textStyle = MonoBodyStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("text_editor_field")
                            )
                        } else {
                            Text(
                                text = viewer.content.ifEmpty { "(Empty file)" },
                                style = MonoBodyStyle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        is FileViewerState.ImageViewer -> {
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }

            Scaffold(
                containerColor = Color(0xFF0A0B0E),
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color(0xCC101216),
                            titleContentColor = Color.White,
                            navigationIconContentColor = Color.White
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.testTag("image_viewer_close")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close image")
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = viewer.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = viewer.subtitle,
                                    style = MonoSmallStyle,
                                    color = Color(0xFFB4B8C4)
                                )
                            }
                        },
                        actions = {
                            if (scale > 1.01f) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0x44FFFFFF),
                                    modifier = Modifier.padding(end = 12.dp)
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%.1f×", scale),
                                        style = MonoSmallStyle,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    )
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = nextScale
                                offset = if (nextScale > 1.01f) offset + pan else Offset.Zero
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = viewer.file,
                        contentDescription = viewer.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                }
            }
        }

        is FileViewerState.HexViewer -> {
            Scaffold(
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.testTag("hex_viewer_close")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close hex viewer")
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = viewer.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = viewer.subtitle,
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    )
                }
            ) { innerPadding ->
                val hScroll = rememberScrollState()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .horizontalScroll(hScroll)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    item {
                        Text(
                            text = "OFFSET  00 01 02 03 04 05 06 07  08 09 0A 0B 0C 0D 0E 0F   ASCII",
                            style = MonoSmallStyle.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    items(viewer.lines) { line ->
                        Text(
                            text = line,
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 1.dp)
                        )
                    }
                }
            }
        }

        is FileViewerState.PdfViewer -> PdfViewerScreen(viewer = viewer, onClose = onClose)
        is FileViewerState.AudioViewer -> AudioViewerScreen(viewer = viewer, onClose = onClose)
        is FileViewerState.VideoViewer -> VideoViewerScreen(viewer = viewer, onClose = onClose)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertiesAndChecksumSheet(
    state: PropertiesSheetState,
    onComputeHashes: () -> Unit,
    onCopyText: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var expectedHash by remember { mutableStateOf("") }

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
                FileTypeBadge(category = state.item.category, size = 48.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.item.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.item.category.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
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
                    PropertyRow("Path", state.item.path)
                    PropertyRow(
                        "Size",
                        if (state.item.isDirectory) {
                            val countText = if (state.item.childCount >= 0) "${state.item.childCount} items" else "Counting…"
                            val sizeText = state.computedFolderSize?.let { " · ${FileSystemEngine.formatBytes(it)}" } ?: ""
                            "$countText$sizeText"
                        } else "${FileSystemEngine.formatBytes(state.item.sizeBytes)} (${state.item.sizeBytes} B)"
                    )
                    PropertyRow("Modified", FileSystemEngine.formatTimestamp(state.item.lastModified))
                    PropertyRow("Permissions", state.item.permissions)
                    if (!state.item.isDirectory) {
                        PropertyRow("MIME Type", FileSystemEngine.guessMimeType(state.item.name))
                    }
                }
            }

            if (!state.item.isDirectory) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Fingerprint,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Cryptographic Checksums", style = MaterialTheme.typography.titleMedium)
                    }
                    if (state.hashes == null && !state.isComputingHashes) {
                        Button(
                            onClick = onComputeHashes,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("compute_checksums_button")
                        ) {
                            Text("Calculate")
                        }
                    }
                }

                if (state.isComputingHashes) {
                    Row(
                        modifier = Modifier.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Streaming CRC32, MD5, SHA-1, SHA-256…", style = MaterialTheme.typography.bodySmall)
                    }
                }

                state.hashError?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                state.hashes?.let { hashes ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HashValueCard("CRC32", hashes.crc32) {
                            clipboard.setText(AnnotatedString(hashes.crc32))
                            onCopyText("CRC32", hashes.crc32)
                        }
                        HashValueCard("MD5", hashes.md5) {
                            clipboard.setText(AnnotatedString(hashes.md5))
                            onCopyText("MD5", hashes.md5)
                        }
                        HashValueCard("SHA-1", hashes.sha1) {
                            clipboard.setText(AnnotatedString(hashes.sha1))
                            onCopyText("SHA-1", hashes.sha1)
                        }
                        HashValueCard(
                            label = "SHA-256",
                            value = hashes.sha256
                        ) {
                            clipboard.setText(AnnotatedString(hashes.sha256))
                            onCopyText("SHA-256", hashes.sha256)
                        }

                        OutlinedTextField(
                            value = expectedHash,
                            onValueChange = { expectedHash = it },
                            label = { Text("Compare against expected hash") },
                            placeholder = { Text("Paste CRC32 / MD5 / SHA-1 / SHA-256") },
                            singleLine = true,
                            textStyle = MonoSmallStyle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("compare_hash_input")
                        )
                        val trimmed = expectedHash.trim().lowercase()
                        if (trimmed.isNotEmpty()) {
                            val matchedAlgo = when (trimmed) {
                                hashes.crc32.lowercase() -> "CRC32"
                                hashes.md5.lowercase() -> "MD5"
                                hashes.sha1.lowercase() -> "SHA-1"
                                hashes.sha256.lowercase() -> "SHA-256"
                                else -> null
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (matchedAlgo != null) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (matchedAlgo != null) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (matchedAlgo != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (matchedAlgo != null) "Exact $matchedAlgo match verified"
                                        else "Does not match any computed hash",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MonoSmallStyle,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun HashValueCard(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
