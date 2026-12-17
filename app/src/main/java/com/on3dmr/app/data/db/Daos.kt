package com.on3dmr.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadTask>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    fun observe(id: Long): Flow<DownloadTask?>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: Long): DownloadTask?

    @Query("SELECT * FROM downloads WHERE state = :state ORDER BY createdAt ASC")
    suspend fun byState(state: String): List<DownloadTask>

    @Query("SELECT * FROM downloads WHERE state IN (:states) ORDER BY createdAt ASC")
    suspend fun byStates(states: List<String>): List<DownloadTask>

    @Insert
    suspend fun insert(task: DownloadTask): Long

    @Update
    suspend fun update(task: DownloadTask)

    @Delete
    suspend fun delete(task: DownloadTask)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE downloads SET state = :state, error = :error, updatedAt = :now WHERE id = :id")
    suspend fun setState(id: Long, state: String, error: String?, now: Long = System.currentTimeMillis())

    @Query("UPDATE downloads SET downloadedBytes = :downloaded, speedBps = :speed, totalBytes = :total, updatedAt = :now WHERE id = :id")
    suspend fun updateProgress(id: Long, downloaded: Long, speed: Long, total: Long, now: Long)

    @Query("UPDATE downloads SET totalBytes = :total WHERE id = :id")
    suspend fun updateTotal(id: Long, total: Long)

    @Query("UPDATE downloads SET downloadedBytes = :downloaded, speedBps = :speed, totalBytes = :total, streamIndex = :index, updatedAt = :now WHERE id = :id")
    suspend fun updateStreamProgress(id: Long, downloaded: Long, speed: Long, total: Long, index: Int, now: Long)

    @Query("UPDATE downloads SET segmentCount = :count WHERE id = :id")
    suspend fun updateSegmentCount(id: Long, count: Int)

    @Query("UPDATE downloads SET state = 'COMPLETED', downloadedBytes = :size, totalBytes = :size, speedBps = 0, error = NULL, filePath = :path, mediaUri = :uri, completedAt = :now, updatedAt = :now WHERE id = :id AND state = 'RUNNING'")
    suspend fun markCompleted(id: Long, size: Long, path: String, uri: String?, now: Long): Int
}

@Dao
interface SegmentDao {
    @Query("SELECT * FROM segments WHERE taskId = :taskId ORDER BY idx")
    suspend fun getForTask(taskId: Long): List<DownloadSegment>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(segments: List<DownloadSegment>)

    @Query("UPDATE segments SET downloaded = :downloaded WHERE taskId = :taskId AND idx = :idx")
    suspend fun updateProgress(taskId: Long, idx: Int, downloaded: Long)

    @Query("DELETE FROM segments WHERE taskId = :taskId")
    suspend fun deleteForTask(taskId: Long)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Bookmark>>

    @Query("SELECT * FROM bookmarks WHERE title LIKE :query OR url LIKE :query ORDER BY createdAt DESC")
    fun search(query: String): Flow<List<Bookmark>>

    @Query("SELECT * FROM bookmarks WHERE title LIKE :query OR url LIKE :query ORDER BY createdAt DESC LIMIT 12")
    suspend fun searchOnce(query: String): List<Bookmark>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC LIMIT 12")
    suspend fun recent(): List<Bookmark>

    @Query("SELECT * FROM bookmarks ORDER BY folder, title")
    suspend fun all(): List<Bookmark>

    @Query("SELECT DISTINCT folder FROM bookmarks")
    suspend fun folders(): List<String>

    @Query("UPDATE bookmarks SET folder = :newName WHERE folder = :oldName")
    suspend fun renameFolder(oldName: String, newName: String)

    @Insert
    suspend fun insert(bookmark: Bookmark): Long

    @Update
    suspend fun update(bookmark: Bookmark)

    @Delete
    suspend fun delete(bookmark: Bookmark)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC")
    fun observeAll(): Flow<List<HistoryEntry>>

    @Query("SELECT * FROM history WHERE title LIKE :query OR url LIKE :query ORDER BY visitedAt DESC LIMIT 200")
    fun search(query: String): Flow<List<HistoryEntry>>

    @Query("SELECT * FROM history WHERE title LIKE :query OR url LIKE :query ORDER BY visitedAt DESC LIMIT 12")
    suspend fun searchOnce(query: String): List<HistoryEntry>

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 12")
    suspend fun recent(): List<HistoryEntry>

    @Query("SELECT * FROM history WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): HistoryEntry?

    @Insert
    suspend fun insert(entry: HistoryEntry): Long

    @Update
    suspend fun update(entry: HistoryEntry)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history WHERE visitedAt < :before")
    suspend fun deleteBefore(before: Long)

    @Query("DELETE FROM history")
    suspend fun clear()
}
