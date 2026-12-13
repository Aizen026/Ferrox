package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.engine.FileThumbnailEngine
import com.example.model.ArchiveFormat
import com.example.model.BackgroundTask
import com.example.model.BrowserTab
import com.example.model.ClipboardState
import com.example.model.FileCategory
import com.example.model.FileItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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

private val FileBadgeShape = RoundedCornerShape(12.dp)
private val FormatPillShape = RoundedCornerShape(6.dp)
private val BreadcrumbChipShape = RoundedCornerShape(8.dp)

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
            .clip(FileBadgeShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (selected) Icons.Filled.Check else categoryIcon(category),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

private val VideoPlayPillBg = Color(0xAA000000)
private val ThumbBorderColor = Color(0x28888888)
private val SelectionScrimColor = Color(0x99000000)
private val WhiteColorFilter = ColorFilter.tint(Color.White)

@Immutable
class PrebuiltFilePainters(
    val categoryPainters: List<Painter>,
    val categoryBgColors: List<Color>,
    val categoryTintFilters: List<ColorFilter>,
    val checkPainter: Painter,
    val playPainter: Painter,
    val morePainter: Painter,
    val onPrimaryFilter: ColorFilter,
    val moreTintFilter: ColorFilter
)

/**
 * Builds all VectorPainters and ColorFilters ONCE per screen/pane instead of running
 * rememberVectorPainter() subcompositions inside every LazyColumn/LazyVerticalGrid row.
 */
@Composable
fun rememberPrebuiltFilePainters(
    onPrimaryColor: Color,
    moreIconTint: Color
): PrebuiltFilePainters {
    val folderPainter = rememberVectorPainter(Icons.Filled.Folder)
    val archivePainter = rememberVectorPainter(Icons.Filled.FolderZip)
    val imagePainter = rememberVectorPainter(Icons.Filled.Image)
    val videoPainter = rememberVectorPainter(Icons.Filled.VideoFile)
    val audioPainter = rememberVectorPainter(Icons.Filled.AudioFile)
    val docPainter = rememberVectorPainter(Icons.Filled.Description)
    val codePainter = rememberVectorPainter(Icons.Filled.Code)
    val apkPainter = rememberVectorPainter(Icons.Filled.Android)
    val otherPainter = rememberVectorPainter(Icons.AutoMirrored.Filled.InsertDriveFile)
    val checkPainter = rememberVectorPainter(Icons.Filled.Check)
    val playPainter = rememberVectorPainter(Icons.Filled.PlayArrow)
    val morePainter = rememberVectorPainter(Icons.Filled.MoreVert)

    return remember(onPrimaryColor, moreIconTint) {
        val categories = FileCategory.entries
        val painters = listOf(
            folderPainter,
            archivePainter,
            imagePainter,
            videoPainter,
            audioPainter,
            docPainter,
            codePainter,
            apkPainter,
            otherPainter
        )
        val bgColors = categories.map { categoryAccentColor(it).copy(alpha = 0.14f) }
        val tintFilters = categories.map { ColorFilter.tint(categoryAccentColor(it)) }
        PrebuiltFilePainters(
            categoryPainters = painters,
            categoryBgColors = bgColors,
            categoryTintFilters = tintFilters,
            checkPainter = checkPainter,
            playPainter = playPainter,
            morePainter = morePainter,
            onPrimaryFilter = ColorFilter.tint(onPrimaryColor),
            moreTintFilter = ColorFilter.tint(moreIconTint)
        )
    }
}

/**
 * Displays the real file thumbnail first whenever the file has one (images, videos, audio album art,
 * APK app icons, PDF first page), falling back seamlessly to the crisp category icon badge.
 *
 * Uses prebuilt VectorPainters (zero per-row vector subcomposition), synchronous RAM cache lookup
 * on frame 0, and defers off-thread decoding while actively flinging so super-fast scrolling
 * stays locked at 60-120fps.
 */
@Composable
fun FileThumbnailOrBadge(
    item: FileItem,
    selected: Boolean,
    size: Dp,
    targetPx: Int,
    primaryColor: Color,
    painters: PrebuiltFilePainters,
    isScrollingProvider: () -> Boolean,
    modifier: Modifier = Modifier
) {
    val catOrd = item.category.ordinal
    if (!item.supportsThumbnail) {
        val bgColor = if (selected) primaryColor else painters.categoryBgColors[catOrd]
        val painter = if (selected) painters.checkPainter else painters.categoryPainters[catOrd]
        val tint = if (selected) painters.onPrimaryFilter else painters.categoryTintFilters[catOrd]
        Box(
            modifier = modifier
                .size(size)
                .clip(FileBadgeShape)
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painter,
                contentDescription = null,
                colorFilter = tint,
                modifier = Modifier.size(size * 0.52f)
            )
        }
        return
    }

    val context = LocalContext.current
    val key = FileThumbnailEngine.cacheKey(item, targetPx)
    var bitmap by remember(key) { mutableStateOf(FileThumbnailEngine.getCached(key)) }

    if (bitmap == null && !FileThumbnailEngine.isKnownMissing(key)) {
        LaunchedEffect(key) {
            if (isScrollingProvider()) {
                delay(20)
            }
            val loaded = FileThumbnailEngine.loadThumbnail(context, item, targetPx)
            if (loaded != null) {
                bitmap = loaded
            }
        }
    }

    val loadedBmp = bitmap
    if (loadedBmp != null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(FileBadgeShape)
                .border(0.5.dp, ThumbBorderColor, FileBadgeShape),
            contentAlignment = Alignment.Center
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
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(16.dp)
                        .background(VideoPlayPillBg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painters.playPainter,
                        contentDescription = null,
                        colorFilter = WhiteColorFilter,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(SelectionScrimColor),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(size * 0.56f)
                            .background(primaryColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painters.checkPainter,
                            contentDescription = null,
                            colorFilter = painters.onPrimaryFilter,
                            modifier = Modifier.size(size * 0.36f)
                        )
                    }
                }
            }
        }
    } else {
        val bgColor = if (selected) primaryColor else painters.categoryBgColors[catOrd]
        val painter = if (selected) painters.checkPainter else painters.categoryPainters[catOrd]
        val tint = if (selected) painters.onPrimaryFilter else painters.categoryTintFilters[catOrd]
        Box(
            modifier = modifier
                .size(size)
                .clip(FileBadgeShape)
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painter,
                contentDescription = null,
                colorFilter = tint,
                modifier = Modifier.size(size * 0.52f)
            )
        }
    }
}

/**
 * Convenience thumbnail-first badge for secondary screens (Storage menu, Archives Hub,
 * Recycle Bin, Duplicate Cleaner, Action Sheets) using the shared canonical RAM + disk cache.
 */
@Composable
fun FileThumbnailBadge(
    item: FileItem,
    size: Dp = 44.dp,
    selected: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (!item.supportsThumbnail) {
        FileTypeBadge(category = item.category, selected = selected, size = size, modifier = modifier)
        return
    }
    val context = LocalContext.current
    val key = FileThumbnailEngine.cacheKey(item, FileThumbnailEngine.LIST_THUMB_PX)
    var bitmap by remember(key) { mutableStateOf(FileThumbnailEngine.getCached(key)) }

    if (bitmap == null && !FileThumbnailEngine.isKnownMissing(key)) {
        LaunchedEffect(key) {
            val loaded = FileThumbnailEngine.loadThumbnail(context, item, FileThumbnailEngine.LIST_THUMB_PX)
            if (loaded != null) {
                bitmap = loaded
            }
        }
    }

    val loadedBmp = bitmap
    if (loadedBmp != null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(FileBadgeShape)
                .border(0.5.dp, ThumbBorderColor, FileBadgeShape),
            contentAlignment = Alignment.Center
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
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .size(16.dp)
                        .background(VideoPlayPillBg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    } else {
        FileTypeBadge(category = item.category, selected = selected, size = size, modifier = modifier)
    }
}

@Composable
fun ArchiveFormatPill(format: ArchiveFormat, modifier: Modifier = Modifier) {
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = CategoryArchiveColor)
    Box(
        modifier = modifier
            .background(CategoryArchiveColor.copy(alpha = 0.15f), FormatPillShape)
            .border(0.75.dp, CategoryArchiveColor.copy(alpha = 0.35f), FormatPillShape)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        BasicText(
            text = format.label,
            style = labelStyle,
            maxLines = 1
        )
    }
}

@Composable
fun BrowserTabStrip(
    tabs: List<BrowserTab>,
    primaryTabId: String,
    secondaryTabId: String?,
    isSplitPane: Boolean,
    focusedPane: Int,
    onSelectTab: (String) -> Unit,
    onAddTab: () -> Unit,
    onCloseTab: (String) -> Unit,
    onToggleSplitPane: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, tab ->
                val isPrimary = tab.id == primaryTabId
                val isSecondary = isSplitPane && tab.id == secondaryTabId
                val isFocused = (focusedPane == 0 && isPrimary) || (focusedPane == 1 && isSecondary)

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isFocused -> MaterialTheme.colorScheme.primaryContainer
                        isPrimary || isSecondary -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = if (isFocused) 1.2.dp else 0.75.dp,
                        color = if (isFocused) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectTab(tab.id) }
                        .testTag("browser_tab_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = if (tabs.size > 1) 4.dp else 10.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isSplitPane && (isPrimary || isSecondary)) {
                            Surface(
                                shape = CircleShape,
                                color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                            ) {
                                Text(
                                    text = if (isPrimary) "1" else "2",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = tab.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                            color = if (isFocused) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 110.dp)
                        )
                        if (tabs.size > 1) {
                            Spacer(Modifier.width(2.dp))
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable { onCloseTab(tab.id) }
                                    .testTag("close_tab_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close tab ${tab.title}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (tabs.size < 6) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onAddTab)
                        .testTag("add_browser_tab_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "New folder tab",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isSplitPane) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = 0.75.dp,
                color = if (isSplitPane) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggleSplitPane)
                .testTag("toggle_split_pane_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Splitscreen,
                    contentDescription = "Toggle split pane",
                    tint = if (isSplitPane) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isSplitPane) "Split" else "Dual",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSplitPane) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun BreadcrumbPathBar(
    currentPath: String,
    onNavigateToPath: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val segments = remember(currentPath) { buildPathSegments(currentPath) }

    LaunchedEffect(currentPath) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { index, (label, fullPath) ->
            val isLast = index == segments.lastIndex
            Box(
                modifier = Modifier
                    .clip(BreadcrumbChipShape)
                    .background(
                        if (isLast) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        else Color.Transparent
                    )
                    .clickable(enabled = !isLast) { onNavigateToPath(fullPath) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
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
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!isLast) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(15.dp)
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
    hasArchivesSelected: Boolean = false,
    isSplitPane: Boolean = false,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onCompress: () -> Unit,
    onBatchExtract: () -> Unit = {},
    onSendToOtherPane: () -> Unit = {},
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
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSplitPane) {
                    DockAction(
                        Icons.Filled.DriveFileMove,
                        "To Pane",
                        "dock_send_other_pane",
                        onSendToOtherPane,
                        accent = MaterialTheme.colorScheme.secondary
                    )
                }
                DockAction(Icons.Filled.ContentCopy, "Copy", "dock_copy", onCopy)
                DockAction(Icons.Filled.ContentCut, "Cut", "dock_cut", onCut)
                DockAction(
                    Icons.Filled.Archive,
                    "Pack",
                    "dock_compress",
                    onCompress,
                    accent = MaterialTheme.colorScheme.primary
                )
                if (hasArchivesSelected) {
                    DockAction(
                        Icons.Filled.Unarchive,
                        "Extract",
                        "dock_batch_extract",
                        onBatchExtract,
                        accent = MaterialTheme.colorScheme.primary
                    )
                }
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
            .padding(horizontal = 10.dp, vertical = 6.dp)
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
fun ConcurrentTasksTray(
    tasks: List<BackgroundTask>,
    onCancelTask: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = tasks.isNotEmpty(),
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tasks.forEach { task ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = task.currentItem,
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!task.isIndeterminate && task.totalCount > 0) {
                                Text(
                                    text = "${(task.progressFraction * 100).toInt()}%",
                                    style = MonoSmallStyle.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            TextButton(
                                onClick = { onCancelTask(task.id) },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.testTag("cancel_task_${task.id}")
                            ) {
                                Text("Cancel")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        if (task.isIndeterminate) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { task.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }
        }
    }
}
