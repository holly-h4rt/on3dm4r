package com.on3dmr.app

import android.content.Context
import com.on3dmr.app.browser.AdBlocker
import com.on3dmr.app.data.db.AppDatabase
import com.on3dmr.app.data.net.Http
import com.on3dmr.app.data.prefs.SettingsRepository
import com.on3dmr.app.data.repo.FileRepository
import com.on3dmr.app.data.repo.LibraryRepository
import com.on3dmr.app.downloader.DownloadEngine
import com.on3dmr.app.stubs.StubFeatures

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase = AppDatabase.get(appContext)
    val settings = SettingsRepository(appContext)
    val library = LibraryRepository(database.bookmarkDao(), database.historyDao())
    val files = FileRepository(appContext)
    val adBlocker = AdBlocker(appContext)
    val downloadEngine = DownloadEngine(
        context = appContext,
        downloadDao = database.downloadDao(),
        segmentDao = database.segmentDao(),
        settingsRepository = settings,
        client = Http.client
    )
    val stubs = StubFeatures()
}
