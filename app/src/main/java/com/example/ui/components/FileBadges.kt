package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.ArchiveFormat
import com.example.model.ClipboardState
import com.example.model.FileCategory
import com.example.model.OperationProgress
import com.example.ui.theme.CategoryApkColor
import com.example.ui.theme.CategoryArchiveColor
import com.example.ui.theme.CategoryAudioColor
import com.example.ui.theme.CategoryCodeColor
import com.example.ui.theme.CategoryDocColor
import com.example.ui.theme.CategoryFolderColor
import com.example.ui.theme.CategoryImageColor
import com.example.ui.theme.CategoryOtherColor
import com.example.ui.theme.CategoryVideoColor
import com.example.ui.theme.MonoSmallStyle
import java.io.File

fun categoryAccentColor(category: FileCategory): Color = when (category) {
    FileCategory.FOLDER -> CategoryFolderColor
    FileCategory.ARCHIVE -> CategoryArchiveColor
    FileCategory.IMAGE -> CategoryImageColor
    FileCategory.VIDEO -> CategoryVideoColor
    FileCategory.AUDIO -> CategoryAudioColor
    FileCategory.DOCUMENT -> CategoryDocColor
    FileCategory.CODE -> CategoryCodeColor
    FileCategory.APK -> CategoryApkColor
    FileCategory.OTHER -> CategoryOtherColor
}

fun categoryIcon(category: FileCategory): ImageVector = when (category) {
    FileCategory.FOLDER -> Icons.Filled.Folder
    FileCategory.ARCHIVE -> Icons.Filled.FolderZip
    FileCategory.IMAGE -> Icons.Filled.Image
    FileCategory.VIDEO -> Icons.Filled.VideoFile
    FileCategory.AUDIO -> Icons.Filled.AudioFile
    FileCategory.DOCUMENT -> Icons.Filled.Description
    FileCategory.CODE -> Icons.Filled.Code
    FileCategory.APK -> Icons.Filled.Android
    FileCategory.OTHER -> Icons.AutoMirrored.Filled.InsertDriveFile
}

@Composable
fun FileTypeBadge(
    category: FileCategory,
    selected: Boolean = false,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val accent = categoryAccentColor(category)
    val bgColor = if (selected) MaterialTheme.colorScheme.primary else accent.copy(alpha = 0.14f)
    val iconTint = if (selected) MaterialTheme.colorScheme.onPrimary else accent

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (selected) Icons.Filled.Check else categoryIcon(category),
            contentDescription = category.label,
            tint = iconTint,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

@Composable
fun ArchiveFormatPill(format: ArchiveFormat, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = CategoryArchiveColor.copy(alpha = 0.15f),
        border = BorderStroke(0.75.dp, CategoryArchiveColor.copy(alpha = 0.35f))
    ) {
        Text(
            text = format.label,
            style = MaterialTheme.typography.labelSmall,
            color = CategoryArchiveColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun BreadcrumbPathBar(
    currentPath: String,
    onNavigateToPath: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val segments = buildPathSegments(currentPath)

    LaunchedEffect(currentPath) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { index, (label, fullPath) ->
            val isLast = index == segments.lastIndex
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isLast) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                } else {
                    Color.Transparent
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isLast) { onNavigateToPath(fullPath) }
                    .testTag("breadcrumb_$index")
            ) {
                Text(
                    text = label,
                    style = MonoSmallStyle.copy(
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (isLast) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
            if (!isLast) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private fun buildPathSegments(rawPath: String): List<Pair<String, String>> {
    if (rawPath.isBlank()) return emptyList()
    val parts = rawPath.split(File.separatorChar).filter { it.isNotEmpty() }
    val result = mutableListOf<Pair<String, String>>()
    val acc = StringBuilder()
    var skipIndex = 0

    // Compress common Android storage prefix into readable root pill
    if (parts.size >= 3 && parts[0] == "storage" && parts[1] == "emulated" && parts[2] == "0") {
        acc.append("/storage/emulated/0")
        result += "Internal" to acc.toString()
        skipIndex = 3
    } else {
        val workspaceIdx = parts.indexOf("FerroxWorkspace")
        if (workspaceIdx >= 0) {
            val wsPath = "/" + parts.subList(0, workspaceIdx + 1).joinToString("/")
            acc.append(wsPath)
            result += "Workspace" to wsPath
            skipIndex = workspaceIdx + 1
        }
    }

    for (i in skipIndex until parts.size) {
        acc.append('/').append(parts[i])
        result += parts[i] to acc.toString()
    }
    return result.ifEmpty { listOf("/" to "/") }
}

@Composable
fun ClipboardPastePill(
    clipboard: ClipboardState,
    onPasteHere: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !clipboard.isEmpty,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (clipboard.isCut) Icons.Filled.ContentCut else Icons.Filled.ContentCopy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${clipboard.count} item(s) ${if (clipboard.isCut) "to move" else "to copy"}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Navigate to destination and tap Paste",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onPasteHere,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("paste_here_button")
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste")
                }
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("clear_clipboard_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear clipboard")
                }
            }
        }
    }
}

@Composable
fun SelectionActionDock(
    selectedCount: Int,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onCompress: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onSelectAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = selectedCount > 0,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 8.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockAction(Icons.Filled.ContentCopy, "Copy", "dock_copy", onCopy)
                DockAction(Icons.Filled.ContentCut, "Cut", "dock_cut", onCut)
                DockAction(
                    Icons.Filled.Archive,
                    "Zip",
                    "dock_compress",
                    onCompress,
                    accent = MaterialTheme.colorScheme.primary
                )
                DockAction(Icons.Filled.Share, "Share", "dock_share", onShare)
                DockAction(Icons.Filled.SelectAll, "All", "dock_select_all", onSelectAll)
                DockAction(
                    Icons.Filled.DeleteOutline,
                    "Delete",
                    "dock_delete",
                    onDelete,
                    accent = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun DockAction(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
    accent: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent
        )
    }
}

@Composable
fun ActiveOperationBanner(
    progress: OperationProgress?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = progress != null,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier
    ) {
        if (progress != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = progress.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = progress.currentItem,
                                style = MonoSmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!progress.isIndeterminate && progress.totalCount > 0) {
                            Text(
                                text = "${(progress.progressFraction * 100).toInt()}%",
                                style = MonoSmallStyle.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TextButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("cancel_operation_button")
                        ) {
                            Text("Cancel")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (progress.isIndeterminate) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { progress.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }
        }
    }
}
