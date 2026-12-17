package com.on3dmr.app.ui.downloads

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.on3dmr.app.AppContainer
import com.on3dmr.app.data.db.DownloadState
import com.on3dmr.app.data.db.DownloadTask
import com.on3dmr.app.data.net.DownloadSpec
import com.on3dmr.app.data.net.StreamType
import com.on3dmr.app.data.repo.FileIntents
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DownloadFilter(val label: String) {
    ALL("All"),
    ONGOING("Downloading"),
    FINISHED("Finished"),
    FAILED("Error")
}

enum class DownloadSort(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    NAME("Name"),
    SIZE("Size")
}

data class StorageInfo(val free: Long, val total: Long) {
    val used: Long get() = (total - free).coerceAtLeast(0)
    val usedFraction: Float get() = if (total > 0) used.toFloat() / total.toFloat() else 0f
}

class DownloadsViewModel(app: Application, private val container: AppContainer) : AndroidViewModel(app) {

    val tasks: StateFlow<List<DownloadTask>> = container.database.downloadDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var filter by mutableStateOf(DownloadFilter.ALL)
    var sort by mutableStateOf(DownloadSort.NEWEST)
    var selected by mutableStateOf<Set<Long>>(emptySet())
    var message by mutableStateOf<String?>(null)
    var storage by mutableStateOf(StorageInfo(container.files.freeSpace(), container.files.totalSpace()))
        private set

    init {
        refreshStorage()
    }

    fun refreshStorage() {
        storage = StorageInfo(container.files.freeSpace(), container.files.totalSpace())
    }

    fun filtered(all: List<DownloadTask>): List<DownloadTask> {
        val matching = all.filter { task ->
            when (filter) {
                DownloadFilter.ALL -> true
                DownloadFilter.ONGOING ->
                    task.state == DownloadState.QUEUED ||
                        task.state == DownloadState.RUNNING ||
                        task.state == DownloadState.PAUSED
                DownloadFilter.FINISHED -> task.state == DownloadState.COMPLETED
                DownloadFilter.FAILED ->
                    task.state == DownloadState.FAILED || task.state == DownloadState.CANCELED
            }
        }
        return when (sort) {
            DownloadSort.NEWEST -> matching.sortedByDescending { it.createdAt }
            DownloadSort.OLDEST -> matching.sortedBy { it.createdAt }
            DownloadSort.NAME -> matching.sortedBy { it.fileName.lowercase() }
            DownloadSort.SIZE -> matching.sortedByDescending { it.totalBytes }
        }
    }

    fun changeFilter(value: DownloadFilter) {
        filter = value
        selected = emptySet()
    }

    fun pause(task: DownloadTask) = container.downloadEngine.pause(task.id)
    fun resume(task: DownloadTask) = container.downloadEngine.resume(task.id)
    fun retry(task: DownloadTask) = container.downloadEngine.retry(task.id)
    fun cancel(task: DownloadTask) = container.downloadEngine.cancel(task.id)

    fun remove(task: DownloadTask, withFile: Boolean) {
        viewModelScope.launch {
            container.downloadEngine.deleteTask(task, withFile)
            selected = selected - task.id
            refreshStorage()
            message = if (withFile) "Deleted ${task.fileName}" else "Removed ${task.fileName} from list"
        }
    }

    fun open(task: DownloadTask) {
        if (!FileIntents.openTask(getApplication(), task)) message = "File is not available"
    }

    fun share(task: DownloadTask) {
        if (!FileIntents.shareTask(getApplication(), task)) message = "File is not available"
    }

    fun redownload(task: DownloadTask) {
        viewModelScope.launch {
            container.downloadEngine.enqueue(
                DownloadSpec(
                    url = task.url,
                    fileName = task.fileName,
                    mimeType = task.mimeType,
                    referer = task.referer,
                    userAgent = task.userAgent,
                    cookies = task.cookies,
                    streamType = StreamType.from(task.streamType),
                    streamMeta = task.streamMeta,
                    totalBytes = task.totalBytes.takeIf { it > 0 }
                )
            )
            message = "Re-download queued"
        }
    }

    fun toggleSelection(id: Long) {
        selected = if (id in selected) selected - id else selected + id
    }

    fun clearSelection() {
        selected = emptySet()
    }

    fun selectAll(all: List<DownloadTask>) {
        selected = all.map { it.id }.toSet()
    }

    fun batchPause(all: List<DownloadTask>) {
        all.filter { it.id in selected && it.state == DownloadState.RUNNING }
            .forEach { container.downloadEngine.pause(it.id) }
        selected = emptySet()
    }

    fun batchResume(all: List<DownloadTask>) {
        all.filter { it.id in selected && it.state != DownloadState.RUNNING }
            .forEach { container.downloadEngine.resume(it.id) }
        selected = emptySet()
    }

    fun batchDelete(all: List<DownloadTask>, withFile: Boolean) {
        val targets = all.filter { it.id in selected }
        viewModelScope.launch {
            targets.forEach { container.downloadEngine.deleteTask(it, withFile) }
            selected = emptySet()
            refreshStorage()
            message = if (withFile) "Deleted ${targets.size} items" else "Removed ${targets.size} items"
        }
    }

    fun consumeMessage() {
        message = null
    }
}
