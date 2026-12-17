package com.on3dmr.app.downloader

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.on3dmr.app.On3DmrApp
import com.on3dmr.app.data.db.DownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container by lazy { (application as On3DmrApp).container }
    private lateinit var notifications: DownloadNotifications

    override fun onCreate() {
        super.onCreate()
        notifications = DownloadNotifications(this)
        notifications.ensureChannel()
        val initial = notifications.buildSummary(1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                DownloadNotifications.SUMMARY_ID,
                initial,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(DownloadNotifications.SUMMARY_ID, initial)
        }
        observeQueue()
    }

    private fun observeQueue() {
        scope.launch {
            combine(
                container.database.downloadDao().observeAll(),
                container.settings.settings
            ) { tasks, settings -> tasks to settings }.collect { (tasks, settings) ->
                val active = tasks.filter { it.isActive }
                if (active.isEmpty()) {
                    notifications.cancel(DownloadNotifications.SUMMARY_ID.toLong())
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collect
                }
                notifications.postSummary(active.size)
                if (settings.notifications) {
                    tasks.forEach { task ->
                        when (task.state) {
                            DownloadState.RUNNING,
                            DownloadState.QUEUED,
                            DownloadState.PAUSED,
                            DownloadState.FAILED,
                            DownloadState.COMPLETED -> notifications.postTask(task)
                            else -> notifications.cancel(task.id)
                        }
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val taskId = intent?.getLongExtra(EXTRA_TASK_ID, -1L) ?: -1L
        if (taskId > 0) {
            when (action) {
                ACTION_PAUSE -> container.downloadEngine.pause(taskId)
                ACTION_RESUME -> container.downloadEngine.resume(taskId)
                ACTION_CANCEL -> container.downloadEngine.cancel(taskId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PAUSE = "com.on3dmr.app.action.PAUSE"
        const val ACTION_RESUME = "com.on3dmr.app.action.RESUME"
        const val ACTION_CANCEL = "com.on3dmr.app.action.CANCEL"
        const val EXTRA_TASK_ID = "task_id"
    }
}
