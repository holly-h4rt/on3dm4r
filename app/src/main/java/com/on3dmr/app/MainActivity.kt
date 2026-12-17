package com.on3dmr.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.on3dmr.app.browser.BrowserViewModel
import com.on3dmr.app.data.prefs.AppSettings
import com.on3dmr.app.files.FilesViewModel
import com.on3dmr.app.navigation.AppRoot
import com.on3dmr.app.navigation.Routes
import com.on3dmr.app.settings.SettingsViewModel
import com.on3dmr.app.ui.downloads.DownloadsViewModel
import com.on3dmr.app.ui.theme.On3DmrTheme
import com.on3dmr.app.util.VMFactory
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val container by lazy { (application as On3DmrApp).container }

    private val browserVm: BrowserViewModel by viewModels {
        VMFactory { BrowserViewModel(application, container) }
    }
    private val downloadsVm: DownloadsViewModel by viewModels {
        VMFactory { DownloadsViewModel(application, container) }
    }
    private val filesVm: FilesViewModel by viewModels {
        VMFactory { FilesViewModel(application, container) }
    }
    private val settingsVm: SettingsViewModel by viewModels {
        VMFactory { SettingsViewModel(container.settings) }
    }

    private var latestSettings = AppSettings()

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val initialRoute: String by lazy {
        if (intent?.getStringExtra(EXTRA_ROUTE) == ROUTE_DOWNLOADS) Routes.DOWNLOADS else Routes.BROWSER
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        requestNotificationPermission()

        setContent {
            val settings by container.settings.settings
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            SideEffect { latestSettings = settings }
            On3DmrTheme(settings.theme) {
                AppRoot(
                    container = container,
                    browserVm = browserVm,
                    downloadsVm = downloadsVm,
                    filesVm = filesVm,
                    settingsVm = settingsVm,
                    settings = settings,
                    startRoute = initialRoute
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.data?.toString() ?: return
        if (data.startsWith("http", true)) {
            browserVm.openExternalUrl(data)
        }
        intent?.setData(null)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onDestroy() {
        if (isFinishing && latestSettings.clearOnExit) {
            browserVm.clearBrowsingData()
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
            val app = application as On3DmrApp
            app.appScope.launch { container.library.clearHistory(null) }
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ROUTE = "route"
        const val ROUTE_DOWNLOADS = "downloads"
    }
}
