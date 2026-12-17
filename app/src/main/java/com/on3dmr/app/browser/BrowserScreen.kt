package com.on3dmr.app.browser

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.text.BasicTextField
import androidx.core.view.WindowCompat
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import com.on3dmr.app.ui.theme.On3DmrPurpleDark
import com.on3dmr.app.ui.theme.On3DmrYellow
import com.on3dmr.app.util.formatBytes

@Composable
fun BrowserScreen(
    vm: BrowserViewModel,
    onOpenDrawer: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val snackbar = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val chromeColor = On3DmrPurpleDark
    var moreMenu by remember { mutableStateOf(false) }

    DisposableEffect(view, chromeColor) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousColor = window?.statusBarColor
        val previousLightIcons = controller?.isAppearanceLightStatusBars
        window?.statusBarColor = chromeColor.toArgb()
        controller?.isAppearanceLightStatusBars = false
        onDispose {
            previousColor?.let { window?.statusBarColor = it }
            previousLightIcons?.let { controller?.isAppearanceLightStatusBars = it }
        }
    }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    Box(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            BrowserTopBar(
                vm = vm,
                focusManager = focusManager,
                moreMenu = moreMenu,
                onMoreMenuChange = { moreMenu = it },
                onOpenDrawer = onOpenDrawer,
                onOpenDownloads = onOpenDownloads,
                onOpenBookmarks = onOpenBookmarks,
                onOpenHistory = onOpenHistory,
                onOpenSettings = onOpenSettings
            )
            Box(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                val tab = vm.activeTab
                if (tab != null) {
                    AndroidView(
                        factory = { context -> android.widget.FrameLayout(context) },
                        modifier = Modifier.fillMaxSize(),
                        update = { container ->
                            val web = tab.webView
                            if (web.parent !== container) {
                                (web.parent as? android.view.ViewGroup)?.removeView(web)
                                container.removeAllViews()
                                container.addView(
                                    web,
                                    android.widget.FrameLayout.LayoutParams(
                                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        }
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                if (tab?.loading?.value == true) {
                    LinearProgressIndicator(
                        progress = { tab.progress.value / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
                        color = MaterialTheme.colorScheme.error,
                        trackColor = MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                    )
                }
                if (vm.showFindBar) {
                    FindBar(vm, Modifier.align(Alignment.TopCenter))
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (vm.isTabSwitcherOpen) {
        TabSwitcherSheet(vm)
    }
    if (vm.showMediaSheet) {
        MediaSheet(vm)
    }
    vm.contextMenu?.let { menu ->
        LinkMenu(vm, menu)
    }
    if (vm.showZoomDialog) {
        ZoomDialog(vm)
    }
    vm.jsDialog?.let { dialog ->
        JsDialog(vm, dialog)
    }
}

@Composable
private fun BrowserTopBar(
    vm: BrowserViewModel,
    focusManager: FocusManager,
    moreMenu: Boolean,
    onMoreMenuChange: (Boolean) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onOpenDrawer, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Default.Menu,
                        contentDescription = "Menu",
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.35f)),
                    modifier = Modifier.clickable { vm.toggleTabSwitcher(true) }
                ) {
                    Text(
                        vm.tabs.size.toString(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            Spacer(Modifier.width(6.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.35f),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (vm.activeTab?.url?.value?.startsWith("https") == true) {
                        Icons.Default.Lock
                    } else {
                        Icons.Default.Public
                    },
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(5.dp))
                BasicTextField(
                    value = vm.omniboxText,
                    onValueChange = vm::onOmniboxChange,
                    modifier = Modifier.weight(1f).onFocusChanged { vm.omniboxFocused = it.isFocused },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(onGo = {
                        vm.submitOmnibox(vm.omniboxText)
                        focusManager.clearFocus()
                    }),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (vm.omniboxText.isEmpty()) {
                                Text(
                                    "Search or enter address",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                if (vm.omniboxText.isNotEmpty()) {
                    IconButton(onClick = { vm.clearOmnibox() }, modifier = Modifier.size(26.dp)) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Clear",
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            IconButton(onClick = { vm.reloadOrStop() }, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (vm.activeTab?.loading?.value == true) Icons.Default.Close else Icons.Default.Refresh,
                    contentDescription = if (vm.activeTab?.loading?.value == true) "Stop loading" else "Reload",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { vm.toggleAdBlock() }, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Default.Block,
                    contentDescription = if (vm.adBlockEnabled) "Disable ad blocking" else "Enable ad blocking",
                    modifier = Modifier.size(20.dp),
                    tint = if (vm.adBlockEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { vm.openMediaSheet() }, modifier = Modifier.size(34.dp)) {
                    BadgedBox(
                        badge = {
                            if (vm.detectedMedia.isNotEmpty()) {
                                Badge(
                                    containerColor = On3DmrYellow,
                                    contentColor = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(vm.detectedMedia.size.toString())
                                }
                            }
                        }
                    ) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = "Detected files",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { onMoreMenuChange(true) }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "More",
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { onMoreMenuChange(false) }) {
                    DropdownMenuItem(
                        text = { Text("Return to on3dmr") },
                        leadingIcon = { Icon(Icons.Default.Menu, contentDescription = null) },
                        onClick = {
                            onOpenDrawer()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("New tab") },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                        onClick = {
                            vm.newTab()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("New incognito tab") },
                        leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                        onClick = {
                            vm.newTab(incognito = true)
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Back") },
                        enabled = vm.activeTab?.canGoBack?.value == true,
                        leadingIcon = { Icon(Icons.Default.ArrowBack, contentDescription = null) },
                        onClick = {
                            vm.goBack()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Forward") },
                        enabled = vm.activeTab?.canGoForward?.value == true,
                        leadingIcon = { Icon(Icons.Default.ArrowForward, contentDescription = null) },
                        onClick = {
                            vm.goForward()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Home") },
                        leadingIcon = { Icon(Icons.Default.Home, contentDescription = null) },
                        onClick = {
                            vm.goHome()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (vm.activeTab?.loading?.value == true) "Stop loading" else "Reload") },
                        leadingIcon = {
                            Icon(
                                if (vm.activeTab?.loading?.value == true) Icons.Default.Close else Icons.Default.Refresh,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            vm.reloadOrStop()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (vm.captureMedia) "Capture audio/video: on" else "Capture audio/video: off") },
                        leadingIcon = {
                            Icon(
                                if (vm.captureMedia) Icons.Default.Check else Icons.Default.Close,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            vm.toggleCaptureMedia(!vm.captureMedia)
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (vm.desktopMode) "Desktop mode: on" else "Desktop mode: off") },
                        leadingIcon = { Icon(Icons.Default.DesktopWindows, contentDescription = null) },
                        onClick = {
                            vm.toggleDesktopMode()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (vm.adBlockEnabled) "Block ads: on" else "Block ads: off") },
                        leadingIcon = { Icon(Icons.Default.Block, contentDescription = null) },
                        onClick = {
                            vm.toggleAdBlock()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Find in page") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        onClick = {
                            vm.showFindBar()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Zoom") },
                        leadingIcon = { Icon(Icons.Default.ZoomIn, contentDescription = null) },
                        onClick = {
                            vm.openZoomDialog()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add bookmark") },
                        leadingIcon = { Icon(Icons.Default.BookmarkAdd, contentDescription = null) },
                        onClick = {
                            vm.addCurrentBookmark()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Bookmarks") },
                        leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                        onClick = {
                            onOpenBookmarks()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("History") },
                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                        onClick = {
                            onOpenHistory()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Downloads") },
                        leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                        onClick = {
                            onOpenDownloads()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        onClick = {
                            onOpenSettings()
                            onMoreMenuChange(false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Close all tabs") },
                        leadingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                        onClick = {
                            vm.closeAllTabs()
                            onMoreMenuChange(false)
                        }
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f))
        if (vm.omniboxFocused && vm.suggestions.isNotEmpty()) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                Column {
                    vm.suggestions.forEach { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    vm.submitOmnibox(suggestion.url)
                                    focusManager.clearFocus()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (suggestion.bookmark) Icons.Default.Bookmark else Icons.Default.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    suggestion.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    suggestion.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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
private fun FindBar(vm: BrowserViewModel, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 4.dp, shadowElevation = 4.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = vm.findQuery,
                onValueChange = vm::updateFindQuery,
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Find in page") }
            )
            Text(
                vm.findMatches.toString(),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            IconButton(onClick = { vm.findPrevious() }) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
            }
            IconButton(onClick = { vm.findNext() }) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
            }
            IconButton(onClick = { vm.closeFindBar() }) {
                Icon(Icons.Default.Close, contentDescription = "Close find bar")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabSwitcherSheet(vm: BrowserViewModel) {
    ModalBottomSheet(
        onDismissRequest = { vm.toggleTabSwitcher(false) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tabs (${vm.tabs.size})", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.closeAllTabs() }) { Text("Close all") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { vm.newTab() }) { Text("New tab") }
                TextButton(onClick = { vm.newTab(incognito = true) }) { Text("New incognito") }
            }
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(vm.tabs, key = { it.id }) { tab ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            vm.selectTab(tab.id)
                            vm.toggleTabSwitcher(false)
                        }
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (tab.incognito) {
                                    Icon(
                                        Icons.Default.VisibilityOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    tab.title.value,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { vm.closeTab(tab.id) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Close tab",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                tab.url.value,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaSheet(vm: BrowserViewModel) {
    val detected = vm.detectedMedia.toList()
    val selected = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(detected) {
        detected.forEach { media ->
            if (!selected.containsKey(media.key)) selected[media.key] = true
        }
    }
    val selectedItems = detected.filter { selected[it.key] != false }

    Dialog(
        onDismissRequest = { vm.dismissMediaSheet() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f),
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "File(s) detected!",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Select any file to download",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = {
                        detected.forEach { selected[it.key] = true }
                    }) { Text("RESET") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (detected.isEmpty()) {
                    Text(
                        "No media detected on this page yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    val allSelected = detected.all { selected[it.key] != false }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val target = !allSelected
                                detected.forEach { selected[it.key] = target }
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = allSelected,
                            onCheckedChange = { checked ->
                                detected.forEach { selected[it.key] = checked }
                            }
                        )
                        Text(
                            "Select files to download",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(detected, key = { it.key }) { media ->
                            val checked = selected[media.key] != false
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selected[media.key] = !checked }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    if (media.audioOnly) Icons.Default.AudioFile else Icons.Default.Movie,
                                    contentDescription = null,
                                    tint = if (checked) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(top = 2.dp).size(30.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        media.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        media.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 2.dp)
                                    ) {
                                        val typeLabel = when {
                                            media.streamType != "FILE" -> media.streamType
                                            media.audioOnly -> "AUDIO"
                                            else -> media.mimeType?.substringAfter('/')?.uppercase() ?: "FILE"
                                        }
                                        TypeBadge(
                                            text = typeLabel,
                                            color = when {
                                                media.streamType != "FILE" -> MaterialTheme.colorScheme.primary
                                                media.audioOnly -> MaterialTheme.colorScheme.tertiary
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                        media.resolution?.let { MetaText(it) }
                                        media.durationSeconds?.let { MetaText(formatDuration(it)) }
                                        media.sizeBytes?.let { MetaText(formatBytes(it)) }
                                        media.segmentCount?.let { MetaText("$it parts") }
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { vm.clearDetectedMedia() }) {
                        Text("CLEAR ALL", color = MaterialTheme.colorScheme.error)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { vm.dismissMediaSheet() }) { Text("CLOSE") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { vm.downloadDetected(selectedItems) },
                            enabled = selectedItems.isNotEmpty()
                        ) { Text("DOWNLOAD") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TypeBadge(text: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(3.dp),
        color = color.copy(alpha = 0.12f),
        modifier = Modifier.padding(end = 6.dp)
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun MetaText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(end = 8.dp)
    )
}

private fun formatDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remaining = seconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, remaining)
    } else {
        "%d:%02d".format(minutes, remaining)
    }
}

@Composable
private fun LinkMenu(vm: BrowserViewModel, menu: LinkContextMenu) {
    AlertDialog(
        onDismissRequest = { vm.dismissContextMenu() },
        title = { Text("Link options") },
        text = {
            Column {
                menu.linkUrl?.let { url ->
                    MenuAction("Open in new tab") {
                        vm.dismissContextMenu()
                        vm.newTab(url)
                    }
                    MenuAction("Download link") { vm.downloadLink(url) }
                }
                menu.imageUrl?.let { url ->
                    MenuAction("Download image") { vm.downloadLink(url) }
                }
                val shareUrl = menu.linkUrl ?: menu.imageUrl
                if (shareUrl != null) {
                    MenuAction("Copy link") {
                        vm.copyText(shareUrl)
                        vm.dismissContextMenu()
                    }
                    MenuAction("Share link") {
                        vm.shareText(shareUrl)
                        vm.dismissContextMenu()
                    }
                }
                if (menu.text != null && menu.text != shareUrl) {
                    MenuAction("Copy text") {
                        vm.copyText(menu.text)
                        vm.dismissContextMenu()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.dismissContextMenu() }) { Text("Close") }
        }
    )
}

@Composable
private fun MenuAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun ZoomDialog(vm: BrowserViewModel) {
    AlertDialog(
        onDismissRequest = { vm.closeZoomDialog() },
        title = { Text("Zoom") },
        text = {
            Column {
                Text("${vm.zoomPercent}%")
                Slider(
                    value = vm.zoomPercent.toFloat(),
                    onValueChange = { vm.setZoom(it.toInt()) },
                    valueRange = 50f..200f,
                    steps = 14
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { vm.zoomOut() }) { Text("A-") }
                    TextButton(onClick = { vm.zoomIn() }) { Text("A+") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.closeZoomDialog() }) { Text("Done") }
        }
    )
}

@Composable
private fun JsDialog(vm: BrowserViewModel, dialog: JsDialogState) {
    var value by remember(dialog) { mutableStateOf(dialog.defaultValue ?: "") }
    val dismiss: (@Composable () -> Unit)? = if (dialog.confirm) {
        { TextButton(onClick = { vm.cancelJsDialog() }) { Text("Cancel") } }
    } else {
        null
    }
    AlertDialog(
        onDismissRequest = { vm.cancelJsDialog() },
        title = { Text("Message from page") },
        text = {
            Column {
                Text(dialog.message)
                if (dialog.defaultValue != null) {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.confirmJsDialog(if (dialog.defaultValue != null) value else null)
            }) { Text("OK") }
        },
        dismissButton = dismiss
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
