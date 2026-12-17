package com.on3dmr.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "downloads", indices = [Index("state"), Index("createdAt")])
data class DownloadTask(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val fileName: String,
    val mimeType: String? = null,
    val dirPath: String? = null,
    val filePath: String? = null,
    val mediaUri: String? = null,
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val state: String = DownloadState.QUEUED,
    val error: String? = null,
    val supportsRanges: Boolean = false,
    val segmentCount: Int = 1,
    val category: String = "other",
    val headersJson: String? = null,
    val cookies: String? = null,
    val userAgent: String? = null,
    val referer: String? = null,
    @ColumnInfo(defaultValue = "FILE")
    val streamType: String = "FILE",
    val streamMeta: String? = null,
    @ColumnInfo(defaultValue = "0")
    val streamIndex: Int = 0,
    val wifiOnly: Boolean = false,
    val speedBps: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val isActive: Boolean
        get() = state == DownloadState.RUNNING || state == DownloadState.QUEUED
}

@Entity(tableName = "segments", primaryKeys = ["taskId", "idx"], indices = [Index("taskId")])
data class DownloadSegment(
    val taskId: Long,
    val idx: Int,
    val start: Long,
    val end: Long,
    val downloaded: Long = 0
) {
    val length: Long get() = if (end >= start) end - start + 1 else -1
}

@Entity(tableName = "bookmarks", indices = [Index("folder"), Index("url")])
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val folder: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "history", indices = [Index(value = ["url"], unique = true), Index("visitedAt")])
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis(),
    val visitCount: Int = 1
)
