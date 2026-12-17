package com.on3dmr.app.browser

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.on3dmr.app.AppContainer
import com.on3dmr.app.data.db.Bookmark
import com.on3dmr.app.ui.components.EmptyState
import com.on3dmr.app.ui.components.On3DmrDivider
import com.on3dmr.app.ui.components.On3DmrTopBar
import com.on3dmr.app.ui.theme.On3DmrAmber
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    container: AppContainer,
    onOpenUrl: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    onBack: () -> Unit
) {
    val bookmarks by container.library.bookmarks.collectAsStateWithLifecycle(initialValue = emptyList())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var message by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var folderFilter by remember { mutableStateOf<String?>(null) }
    var editTarget by remember { mutableStateOf<Bookmark?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val folders = remember(bookmarks) {
        bookmarks.map { it.folder }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = bookmarks.filter { bookmark ->
        (folderFilter == null || bookmark.folder == folderFilter) &&
            (query.isBlank() ||
                bookmark.title.contains(query, ignoreCase = true) ||
                bookmark.url.contains(query, ignoreCase = true))
    }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            message = null
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val html = container.library.exportHtml()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(html.toByteArray()) }
                    message = "Bookmarks exported"
                }.onFailure { message = "Export failed: ${it.message}" }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val html = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val count = container.library.importHtml(html)
                    message = "$count bookmarks imported"
                }.onFailure { message = "Import failed: ${it.message}" }
            }
        }
    }

    Scaffold(
        topBar = {
            On3DmrTopBar(
                title = { Text("Bookmarks") },
                navigationIcon = {
                    Row {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { importLauncher.launch(arrayOf("text/html", "text/plain")) }) {
                        Icon(Icons.Default.FileDownload, contentDescription = "Import bookmarks")
                    }
                    IconButton(onClick = { exportLauncher.launch("on3dmr-bookmarks.html") }) {
                        Icon(Icons.Default.FileUpload, contentDescription = "Export bookmarks")
                    }
                    IconButton(onClick = {
                        editTarget = null
                        showEditor = true
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "Add bookmark")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                singleLine = true,
                label = { Text("Search bookmarks") }
            )
            if (folders.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = folderFilter == null,
                        onClick = { folderFilter = null },
                        label = { Text("All") }
                    )
                    folders.take(4).forEach { folder ->
                        FilterChip(
                            selected = folderFilter == folder,
                            onClick = { folderFilter = folder },
                            label = { Text(folder) }
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Default.Bookmark,
                        title = "No bookmarks",
                        subtitle = "Add pages from the browser menu or import an HTML bookmark file."
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
                    itemsIndexed(filtered, key = { _, bookmark -> bookmark.id }) { index, bookmark ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (index % 2 == 1) MaterialTheme.colorScheme.surfaceVariant
                                    else MaterialTheme.colorScheme.surface
                                )
                                .clickable { onOpenUrl(bookmark.url) }
                                .padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = On3DmrAmber
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    bookmark.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    bookmark.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (bookmark.folder.isNotBlank()) {
                                    Text(
                                        bookmark.folder,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(onClick = {
                                editTarget = bookmark
                                showEditor = true
                            }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit")
                            }
                        }
                        On3DmrDivider()
                    }
                }
            }
        }
    }

    if (showEditor) {
        BookmarkEditorDialog(
            bookmark = editTarget,
            folders = folders,
            onDismiss = { showEditor = false },
            onSave = { title, url, folder ->
                scope.launch {
                    if (editTarget == null) {
                        container.library.addBookmark(title, url, folder)
                    } else {
                        container.library.updateBookmark(editTarget!!.copy(title = title, url = url, folder = folder))
                    }
                    message = "Bookmark saved"
                }
                showEditor = false
            },
            onDelete = {
                scope.launch {
                    editTarget?.let { container.library.deleteBookmark(it) }
                    message = "Bookmark deleted"
                }
                showEditor = false
            }
        )
    }
}

@Composable
private fun BookmarkEditorDialog(
    bookmark: Bookmark?,
    folders: List<String>,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember(bookmark?.id) { mutableStateOf(bookmark?.title.orEmpty()) }
    var url by remember(bookmark?.id) { mutableStateOf(bookmark?.url.orEmpty()) }
    var folder by remember(bookmark?.id) { mutableStateOf(bookmark?.folder.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (bookmark == null) "New bookmark" else "Edit bookmark") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    label = { Text("URL") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    singleLine = true,
                    label = { Text("Folder (optional)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
                if (folders.isNotEmpty()) {
                    Text(
                        "Existing folders: ${folders.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                if (bookmark != null) {
                    TextButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Text("Delete bookmark")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title.trim(), url.trim(), folder.trim()) },
                enabled = url.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
