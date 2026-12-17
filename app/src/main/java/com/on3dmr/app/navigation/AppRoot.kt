package com.on3dmr.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.on3dmr.app.AppContainer
import com.on3dmr.app.browser.BookmarksScreen
import com.on3dmr.app.browser.BrowserScreen
import com.on3dmr.app.browser.BrowserViewModel
import com.on3dmr.app.browser.HistoryScreen
import com.on3dmr.app.data.prefs.AppSettings
import com.on3dmr.app.files.FilesScreen
import com.on3dmr.app.files.FilesViewModel
import com.on3dmr.app.settings.SettingsScreen
import com.on3dmr.app.settings.SettingsViewModel
import com.on3dmr.app.ui.downloads.DownloadsScreen
import com.on3dmr.app.ui.downloads.DownloadsViewModel
import kotlinx.coroutines.launch

object Routes {
    const val BROWSER = "browser"
    const val DOWNLOADS = "downloads"
    const val FILES = "files"
    const val SETTINGS = "settings"
    const val BOOKMARKS = "bookmarks"
    const val HISTORY = "history"
}

@Composable
fun AppRoot(
    container: AppContainer,
    browserVm: BrowserViewModel,
    downloadsVm: DownloadsViewModel,
    filesVm: FilesViewModel,
    settingsVm: SettingsViewModel,
    settings: AppSettings,
    startRoute: String = Routes.BROWSER
) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: startRoute
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun openDrawer() {
        scope.launch { drawerState.open() }
    }

    fun navigateFromDrawer(target: String) {
        scope.launch {
            drawerState.close()
            navigate(nav, target)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            On3DmrDrawer(
                currentRoute = route,
                onNavigate = ::navigateFromDrawer
            )
        }
    ) {
        NavHost(
            navController = nav,
            startDestination = startRoute,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(Routes.BROWSER) {
                BrowserScreen(
                    vm = browserVm,
                    onOpenDrawer = ::openDrawer,
                    onOpenDownloads = { navigate(nav, Routes.DOWNLOADS) },
                    onOpenBookmarks = { nav.navigate(Routes.BOOKMARKS) },
                    onOpenHistory = { nav.navigate(Routes.HISTORY) },
                    onOpenSettings = { navigate(nav, Routes.SETTINGS) }
                )
            }
            composable(Routes.DOWNLOADS) {
                DownloadsScreen(
                    vm = downloadsVm,
                    onOpenDrawer = ::openDrawer,
                    onOpenFiles = { navigate(nav, Routes.FILES) },
                    onOpenBrowser = { navigate(nav, Routes.BROWSER) }
                )
            }
            composable(Routes.FILES) {
                FilesScreen(filesVm, onOpenDrawer = ::openDrawer)
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(settingsVm, container.adBlocker.size, onOpenDrawer = ::openDrawer)
            }
            composable(Routes.BOOKMARKS) {
                BookmarksScreen(
                    container = container,
                    onOpenUrl = { url ->
                        browserVm.loadUrl(url)
                        nav.popBackStack(Routes.BROWSER, false)
                    },
                    onOpenDrawer = ::openDrawer,
                    onBack = { nav.popBackStack() }
                )
            }
            composable(Routes.HISTORY) {
                HistoryScreen(
                    container = container,
                    onOpenUrl = { url ->
                        browserVm.loadUrl(url)
                        nav.popBackStack(Routes.BROWSER, false)
                    },
                    onOpenDrawer = ::openDrawer,
                    onBack = { nav.popBackStack() }
                )
            }
        }
    }
}

@Composable
private fun On3DmrDrawer(
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    ModalDrawerSheet(
        modifier = Modifier.width(300.dp).fillMaxHeight(),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Surface(color = MaterialTheme.colorScheme.primary) {
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "on3dmr",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Text(
                        "Browser & Download Manager",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        DrawerItem("Browser", Icons.Default.Language, currentRoute == Routes.BROWSER, onNavigate, Routes.BROWSER)
        DrawerItem("Downloads", Icons.Default.Download, currentRoute == Routes.DOWNLOADS, onNavigate, Routes.DOWNLOADS)
        DrawerItem("Files", Icons.Default.Folder, currentRoute == Routes.FILES, onNavigate, Routes.FILES)
        DrawerItem("Bookmarks", Icons.Default.Bookmark, currentRoute == Routes.BOOKMARKS, onNavigate, Routes.BOOKMARKS)
        DrawerItem("History", Icons.Default.History, currentRoute == Routes.HISTORY, onNavigate, Routes.HISTORY)
        DrawerItem("Settings", Icons.Default.Settings, currentRoute == Routes.SETTINGS, onNavigate, Routes.SETTINGS)
        Spacer(Modifier.weight(1f))
        Text(
            "on3dmr 1.0.0",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(20.dp)
        )
    }
}

@Composable
private fun DrawerItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onNavigate: (String) -> Unit,
    route: String
) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { Icon(icon, contentDescription = null) },
        selected = selected,
        onClick = { onNavigate(route) },
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

private fun navigate(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo(nav.graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
