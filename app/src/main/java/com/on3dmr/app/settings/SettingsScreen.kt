package com.on3dmr.app.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.on3dmr.app.data.prefs.SearchEngine
import com.on3dmr.app.data.prefs.ThemeMode
import com.on3dmr.app.ui.components.On3DmrDivider
import com.on3dmr.app.ui.components.On3DmrTopBar
import com.on3dmr.app.ui.components.SectionCard
import com.on3dmr.app.ui.components.SettingSlider
import com.on3dmr.app.ui.components.SettingSwitch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: SettingsViewModel, adBlockHosts: Int, onOpenDrawer: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var showHomepage by remember { mutableStateOf(false) }
    var showSubdir by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            On3DmrTopBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            SectionCard("Download") {
                SettingSlider(
                    title = "Concurrent downloads",
                    valueLabel = "${settings.maxConcurrent}",
                    value = settings.maxConcurrent.toFloat(),
                    valueRange = 1f..8f,
                    steps = 6,
                    onValueChange = { vm.setMaxConcurrent(it.toInt()) }
                )
                SettingSlider(
                    title = "Segments per download",
                    valueLabel = "${settings.segments}",
                    value = settings.segments.toFloat(),
                    valueRange = 1f..16f,
                    steps = 14,
                    onValueChange = { vm.setSegments(it.toInt()) }
                )
                SettingSlider(
                    title = "Speed limit",
                    valueLabel = if (settings.speedLimitKbps == 0) "Unlimited" else "${settings.speedLimitKbps} KB/s",
                    value = settings.speedLimitKbps.toFloat(),
                    valueRange = 0f..10240f,
                    steps = 19,
                    onValueChange = { vm.setSpeedLimit(it.toInt()) }
                )
                SettingSwitch(
                    title = "Wi-Fi only",
                    subtitle = "Only start downloads on unmetered networks",
                    checked = settings.wifiOnly,
                    onCheckedChange = vm::setWifiOnly
                )
                SettingSwitch(
                    title = "Notifications",
                    subtitle = "Show progress notifications",
                    checked = settings.notifications,
                    onCheckedChange = vm::setNotifications
                )
                SettingRow(
                    title = "Default folder",
                    value = settings.downloadSubdir.ifBlank { "on3dmr (default)" },
                    onClick = { showSubdir = true }
                )
            }

            SectionCard("Browser") {
                SearchEngineRow(
                    current = settings.searchEngine,
                    onSelect = vm::setSearchEngine
                )
                SettingRow(
                    title = "Homepage",
                    value = settings.homepage,
                    onClick = { showHomepage = true }
                )
                SettingSwitch(
                    title = "Desktop mode by default",
                    subtitle = "Request desktop sites",
                    checked = settings.desktopMode,
                    onCheckedChange = vm::setDesktopMode
                )
                SettingSwitch(
                    title = "Ad and tracker blocking",
                    subtitle = "$adBlockHosts bundled filter rules",
                    checked = settings.adBlock,
                    onCheckedChange = vm::setAdBlock
                )
                SettingSwitch(
                    title = "Capture audio/video",
                    subtitle = "Detect HLS/DASH streams and media files on pages",
                    checked = settings.captureMedia,
                    onCheckedChange = vm::setCaptureMedia
                )
                SettingSwitch(
                    title = "Open new tabs incognito",
                    subtitle = "No history and no cache persistence",
                    checked = settings.incognitoDefault,
                    onCheckedChange = vm::setIncognitoDefault
                )
                SettingSwitch(
                    title = "Clear data on exit",
                    subtitle = "Clear history and web storage when the app closes",
                    checked = settings.clearOnExit,
                    onCheckedChange = vm::setClearOnExit
                )
            }

            SectionCard("Appearance") {
                ThemeRow(current = settings.theme, onSelect = vm::setTheme)
                SettingRow(
                    title = "Language",
                    value = "System default",
                    onClick = { }
                )
            }

            SectionCard("About") {
                SettingRow(title = "Version", value = "1.0.0", onClick = { })
                SettingRow(title = "ABI", value = "arm64-v8a only", onClick = { })
                Text(
                    "HLS/DASH stream sniffing and segmented downloads are supported. Torrent and cloud sync remain stubbed extension points.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }

    if (showHomepage) {
        TextInputDialog(
            title = "Homepage",
            initial = settings.homepage,
            onDismiss = { showHomepage = false },
            onConfirm = {
                vm.setHomepage(it)
                showHomepage = false
            }
        )
    }

    if (showSubdir) {
        TextInputDialog(
            title = "Default folder",
            initial = settings.downloadSubdir,
            onDismiss = { showSubdir = false },
            onConfirm = {
                vm.setDownloadSubdir(it)
                showSubdir = false
            }
        )
    }
}

@Composable
private fun TextInputDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text("Value") }
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SettingRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
    On3DmrDivider()
}

@Composable
private fun SearchEngineRow(current: SearchEngine, onSelect: (SearchEngine) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { expanded = true }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Search engine", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(
                current.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SearchEngine.entries.forEach { engine ->
                DropdownMenuItem(
                    text = { Text(engine.label) },
                    onClick = {
                        onSelect(engine)
                        expanded = false
                    }
                )
            }
        }
    }
    On3DmrDivider()
}

@Composable
private fun ThemeRow(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Theme", style = MaterialTheme.typography.bodyLarge)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = current == mode,
                    onClick = { onSelect(mode) },
                    label = { Text(mode.label) }
                )
            }
        }
    }
    On3DmrDivider()
}
