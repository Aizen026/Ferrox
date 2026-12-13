package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.example.engine.FileSystemEngine
import com.example.model.ArchiveFormat
import com.example.model.FileCategory
import com.example.ui.components.ArchiveFormatPill
import com.example.ui.components.FileTypeBadge
import com.example.ui.theme.MonoSmallStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class SafDocEntry(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val length: Long,
    val lastModified: Long,
    val category: FileCategory,
    val archiveFormat: ArchiveFormat?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafTreeBrowserScreen(
    rootTreeUriString: String,
    onImportDocument: (Uri) -> Unit,
    onOpenArchiveUri: (Uri) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val dirStack = remember(rootTreeUriString) { mutableStateListOf<DocumentFile>() }
    var entries by remember { mutableStateOf<List<SafDocEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val currentDir = dirStack.lastOrNull()

    LaunchedEffect(rootTreeUriString) {
        isLoading = true
        val rootDoc = withContext(Dispatchers.IO) {
            runCatching { DocumentFile.fromTreeUri(context, Uri.parse(rootTreeUriString)) }.getOrNull()
        }
        if (rootDoc != null && rootDoc.canRead()) {
            dirStack.clear()
            dirStack.add(rootDoc)
            errorMessage = null
        } else {
            errorMessage = "Mounted folder permission is no longer available. Remove and re-mount it."
            isLoading = false
        }
    }

    LaunchedEffect(currentDir) {
        val dir = currentDir ?: return@LaunchedEffect
        isLoading = true
        entries = withContext(Dispatchers.IO) {
            runCatching {
                dir.listFiles().mapNotNull { doc ->
                    val name = doc.name ?: return@mapNotNull null
                    val isDir = doc.isDirectory
                    val fmt = if (!isDir) ArchiveFormat.detect(name) else null
                    val cat = if (isDir) FileCategory.FOLDER else FileSystemEngine.classifyFile(File(name))
                    SafDocEntry(
                        uri = doc.uri,
                        name = name,
                        isDirectory = isDir,
                        length = if (isDir) 0L else doc.length(),
                        lastModified = doc.lastModified(),
                        category = cat,
                        archiveFormat = fmt
                    )
                }.sortedWith(compareByDescending<SafDocEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
            }.getOrDefault(emptyList())
        }
        isLoading = false
    }

    BackHandler {
        if (dirStack.size > 1) {
            dirStack.removeAt(dirStack.lastIndex)
        } else {
            onClose()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (dirStack.size > 1) dirStack.removeAt(dirStack.lastIndex) else onClose()
                        },
                        modifier = Modifier.testTag("saf_browser_back")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = currentDir?.name ?: "SAF Folder",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Mounted via Storage Access Framework",
                            style = MonoSmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                errorMessage != null -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                entries.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("Empty SAF directory", style = MaterialTheme.typography.titleMedium)
                    }
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(entries, key = { it.uri.toString() }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (entry.isDirectory) {
                                            val next = currentDir?.findFile(entry.name)
                                            if (next != null) dirStack.add(next)
                                        } else if (entry.archiveFormat != null) {
                                            onOpenArchiveUri(entry.uri)
                                        } else {
                                            onImportDocument(entry.uri)
                                        }
                                    }
                                    .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FileTypeBadge(category = entry.category, size = 42.dp)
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
                                        entry.archiveFormat?.let { fmt ->
                                            Spacer(Modifier.width(8.dp))
                                            ArchiveFormatPill(fmt)
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (entry.isDirectory) "Folder"
                                        else "${FileSystemEngine.formatBytes(entry.length)} · ${FileSystemEngine.formatTimestamp(entry.lastModified)}",
                                        style = MonoSmallStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!entry.isDirectory) {
                                    IconButton(onClick = { onImportDocument(entry.uri) }) {
                                        Icon(
                                            Icons.Filled.Download,
                                            contentDescription = "Copy ${entry.name} to current folder",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 72.dp, end = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                    }
                }
            }
        }
    }
}
