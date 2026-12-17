package com.on3dmr.app.ui.downloads

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.on3dmr.app.data.db.DownloadState
import com.on3dmr.app.data.db.DownloadTask
import com.on3dmr.app.ui.components.EmptyState
import com.on3dmr.app.ui.components.On3DmrDivider
import com.on3dmr.app.ui.components.On3DmrTabRow
import com.on3dmr.app.ui.theme.On3DmrAmber
import com.on3dmr.app.ui.theme.On3DmrGreen
import com.on3dmr.app.ui.theme.On3DmrPurple
import com.on3dmr.app.ui.theme.On3DmrRed
import com.on3dmr.app.util.formatBytes
import com.on3dmr.app.util.formatDate
import com.on3dmr.app.util.formatEta
import com.on3dmr.app.util.formatSpeed

@Composable
fun DownloadsScreen(
    vm: DownloadsViewModel,
    onOpenDrawer: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenBrowser: () -> Unit
) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<DownloadTask?>(null) }
    var batchDeleteDialog by remember { mutableStateOf(false) }

    val filtered = vm.filtered(tasks).filter { task ->
        query.isBlank() ||
            task.fileName.contains(query, ignoreCase = true) ||
            task.url.contains(query, ignoreCase = true)
    }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    val downloading = tasks.count {
        it.state == DownloadState.QUEUED || it.state == DownloadState.RUNNING || it.state == DownloadState.PAUSED
    }
    val finished = tasks.count { it.state == DownloadState.COMPLETED }
    val errors = tasks.count { it.state == DownloadState.FAILED || it.state == DownloadState.CANCELED }

    Scaffold(
        topBar = {
            DownloadsTopBar(
                vm = vm,
                onOpenDrawer = onOpenDrawer,
                searchOpen = searchOpen,
                query = query,
                onQueryChange = { query = it },
                onToggleSearch = {
                    searchOpen = !searchOpen
                    if (!searchOpen) query = ""
                },
                onSelectAll = { vm.selectAll(filtered) },
                onOpenFiles = onOpenFiles,
                onOpenBrowser = onOpenBrowser
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            On3DmrTabRow(
                labels = listOf(
                    "All (${tasks.size})",
                    "Downloading ($downloading)",
                    "Finished ($finished)",
                    "Error ($errors)"
                ),
                selectedIndex = vm.filter.ordinal,
                onSelect = { index -> vm.changeFilter(DownloadFilter.entries[index]) }
            )
            if (vm.selected.isNotEmpty()) {
                SelectionBar(vm = vm, tasks = tasks, onDelete = { batchDeleteDialog = true })
            }
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Default.Download,
                        title = if (query.isNotBlank()) "No matching downloads"
                        else when (vm.filter) {
                            DownloadFilter.ALL -> "No downloads yet"
                            DownloadFilter.ONGOING -> "No active downloads"
                            DownloadFilter.FINISHED -> "No finished downloads"
                            DownloadFilter.FAILED -> "No failed downloads"
                        },
                        subtitle = if (query.isNotBlank()) "Try a different file name or URL."
                        else "Downloads started from the browser will appear here."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    itemsIndexed(filtered, key = { _, task -> task.id }) { index, task ->
                        DownloadRow(
                            task = task,
                            vm = vm,
                            selected = task.id in vm.selected,
                            alternate = index % 2 == 1,
                            onDeleteRequest = { deleteTarget = it }
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Remove download?") },
            text = { Text("Delete \"${target.fileName}\" from the device or only remove it from the list?") },
            confirmButton = {
                TextButton(onClick = {
                    vm.remove(target, true)
                    deleteTarget = null
                }) { Text("Delete file") }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.remove(target, false)
                    deleteTarget = null
                }) { Text("Remove only") }
            }
        )
    }

    if (batchDeleteDialog) {
        AlertDialog(
            onDismissRequest = { batchDeleteDialog = false },
            title = { Text("Delete ${vm.selected.size} items?") },
            text = { Text("Delete the selected downloads and their files?") },
            confirmButton = {
                TextButton(onClick = {
                    vm.batchDelete(tasks, true)
                    batchDeleteDialog = false
                }) { Text("Delete files") }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.batchDelete(tasks, false)
                    batchDeleteDialog = false
                }) { Text("Remove only") }
            }
        )
    }
}

@Composable
private fun DownloadsTopBar(
    vm: DownloadsViewModel,
    onOpenDrawer: () -> Unit,
    searchOpen: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onSelectAll: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenBrowser: () -> Unit
) {
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    val iconTint = MaterialTheme.colorScheme.onPrimary

    Surface(color = MaterialTheme.colorScheme.primary) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onOpenDrawer, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Menu, contentDescription = "Menu", tint = iconTint)
                }
                Text(
                    "on3dmr",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = iconTint,
                    modifier = Modifier.padding(start = 2.dp)
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onToggleSearch, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Default.Search, contentDescription = "Search", tint = iconTint)
                }
                Box {
                    IconButton(onClick = { sortMenu = true }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.FilterList, contentDescription = "Sort", tint = iconTint)
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        DownloadSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                leadingIcon = {
                                    if (vm.sort == option) {
                                        Icon(Icons.Default.Check, contentDescription = null)
                                    }
                                },
                                onClick = {
                                    vm.sort = option
                                    sortMenu = false
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = onOpenBrowser, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Default.Language, contentDescription = "Browser", tint = iconTint)
                }
                IconButton(onClick = onOpenFiles, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Default.Folder, contentDescription = "Files", tint = iconTint)
                }
                Box {
                    IconButton(onClick = { moreMenu = true }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More", tint = iconTint)
                    }
                    DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Select all") },
                            leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null) },
                            onClick = {
                                onSelectAll()
                                moreMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Files") },
                            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null) },
                            onClick = {
                                onOpenFiles()
                                moreMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Browser") },
                            leadingIcon = { Icon(Icons.Default.Language, contentDescription = null) },
                            onClick = {
                                onOpenBrowser()
                                moreMenu = false
                            }
                        )
                    }
                }
            }
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    placeholder = { Text("Search downloads") },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(30.dp)) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surface,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
    }
}

@Composable
private fun SelectionBar(vm: DownloadsViewModel, tasks: List<DownloadTask>, onDelete: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.clearSelection() }) {
                Icon(Icons.Default.Close, contentDescription = "Clear selection")
            }
            Text(
                "${vm.selected.size} selected",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            IconButton(onClick = { vm.batchPause(tasks) }) {
                Icon(Icons.Default.Pause, contentDescription = "Pause selected")
            }
            IconButton(onClick = { vm.batchResume(tasks) }) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Resume selected")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete selected")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadRow(
    task: DownloadTask,
    vm: DownloadsViewModel,
    selected: Boolean,
    alternate: Boolean,
    onDeleteRequest: (DownloadTask) -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val resumable = task.supportsRanges || task.streamType != "FILE"
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    alternate -> MaterialTheme.colorScheme.surfaceVariant
                    else -> MaterialTheme.colorScheme.surface
                }
            )
            .combinedClickable(
                onClick = { if (vm.selected.isNotEmpty()) vm.toggleSelection(task.id) },
                onLongClick = { vm.toggleSelection(task.id) }
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(categoryColor(task.category), RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconFor(task.category),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(23.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        task.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "(",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Resume: ${if (resumable) "Yes" else "No"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (resumable) On3DmrGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        ")",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(1.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        progressLine(task),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stateLabel(task),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor(task),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    val detail = rightDetail(task)
                    if (detail.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "More",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    when (task.state) {
                        DownloadState.RUNNING, DownloadState.QUEUED -> {
                            MenuItem("Pause", Icons.Default.Pause) { vm.pause(task) }
                            MenuItem("Cancel", Icons.Default.Close) { vm.cancel(task) }
                            MenuItem("Delete", Icons.Default.Delete) { onDeleteRequest(task) }
                        }
                        DownloadState.PAUSED -> {
                            MenuItem("Resume", Icons.Default.PlayArrow) { vm.resume(task) }
                            MenuItem("Cancel", Icons.Default.Close) { vm.cancel(task) }
                            MenuItem("Delete", Icons.Default.Delete) { onDeleteRequest(task) }
                        }
                        DownloadState.FAILED, DownloadState.CANCELED -> {
                            MenuItem("Retry", Icons.Default.Refresh) { vm.retry(task) }
                            MenuItem("Delete", Icons.Default.Delete) { onDeleteRequest(task) }
                        }
                        DownloadState.COMPLETED -> {
                            MenuItem("Open", Icons.Default.OpenInNew) { vm.open(task) }
                            MenuItem("Share", Icons.Default.Share) { vm.share(task) }
                            MenuItem("Re-download", Icons.Default.Refresh) { vm.redownload(task) }
                            MenuItem("Delete", Icons.Default.Delete) { onDeleteRequest(task) }
                        }
                    }
                }
            }
        }
        if (task.state == DownloadState.RUNNING || task.state == DownloadState.PAUSED ||
            task.state == DownloadState.QUEUED
        ) {
            if (task.totalBytes > 0) {
                LinearProgressIndicator(
                    progress = { task.progressFraction },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }
        On3DmrDivider()
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick
    )
}

private fun progressLine(task: DownloadTask): String = when (task.state) {
    DownloadState.RUNNING, DownloadState.PAUSED -> {
        if (task.totalBytes > 0) {
            "${(task.progressFraction * 100).toInt()}% | ${formatBytes(task.totalBytes)}"
        } else {
            "${formatBytes(task.downloadedBytes)} downloaded"
        }
    }
    DownloadState.QUEUED -> "Waiting"
    DownloadState.COMPLETED -> "100% | ${formatBytes(if (task.totalBytes > 0) task.totalBytes else task.downloadedBytes)}"
    DownloadState.FAILED -> task.error ?: "Download failed"
    DownloadState.CANCELED -> "Canceled"
    else -> task.state.lowercase()
}

private fun rightDetail(task: DownloadTask): String = when (task.state) {
    DownloadState.RUNNING -> {
        val eta = if (task.speedBps > 0 && task.totalBytes > task.downloadedBytes) {
            formatEta((task.totalBytes - task.downloadedBytes) / task.speedBps)
        } else {
            ""
        }
        eta.ifEmpty { formatSpeed(task.speedBps) }
    }
    DownloadState.PAUSED -> formatEta((task.updatedAt - task.createdAt) / 1000)
    DownloadState.COMPLETED -> {
        val elapsed = ((task.completedAt ?: task.updatedAt) - task.createdAt) / 1000
        formatEta(elapsed).ifEmpty { formatDate(task.completedAt ?: task.updatedAt).substringAfter(" ") }
    }
    DownloadState.FAILED -> "Retry"
    else -> ""
}

private fun stateLabel(task: DownloadTask): String = when (task.state) {
    DownloadState.RUNNING -> "Downloading"
    DownloadState.QUEUED -> "Queued"
    DownloadState.PAUSED -> "Paused"
    DownloadState.COMPLETED -> "Completed"
    DownloadState.FAILED -> "Error"
    DownloadState.CANCELED -> "Canceled"
    else -> task.state
}

@Composable
private fun statusColor(task: DownloadTask): Color = when (task.state) {
    DownloadState.COMPLETED -> MaterialTheme.colorScheme.onSurfaceVariant
    DownloadState.RUNNING -> MaterialTheme.colorScheme.primary
    DownloadState.PAUSED -> MaterialTheme.colorScheme.tertiary
    DownloadState.FAILED -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun categoryColor(category: String): Color = when (category) {
    "videos" -> On3DmrRed
    "music" -> On3DmrPurple
    "images" -> On3DmrAmber
    "documents" -> Color(0xFF3D7FC4)
    "apks" -> On3DmrGreen
    "archives" -> Color(0xFFB26A00)
    else -> Color(0xFF6E6A75)
}

private fun iconFor(category: String): ImageVector = when (category) {
    "videos" -> Icons.Default.Movie
    "music" -> Icons.Default.MusicNote
    "images" -> Icons.Default.Image
    "documents" -> Icons.Default.Description
    "apks" -> Icons.Default.Apps
    "archives" -> Icons.Default.Folder
    else -> Icons.Default.InsertDriveFile
}


