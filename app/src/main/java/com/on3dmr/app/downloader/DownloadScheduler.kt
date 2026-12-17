package com.on3dmr.app.downloader

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

object DownloadScheduler {
    fun ensureRunning(context: Context) {
        val intent = Intent(context, DownloadService::class.java)
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }
}
