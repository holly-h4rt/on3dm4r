package com.on3dmr.app.data.repo

import com.on3dmr.app.data.db.Bookmark
import com.on3dmr.app.data.db.BookmarkDao
import com.on3dmr.app.data.db.HistoryDao
import com.on3dmr.app.data.db.HistoryEntry
import kotlinx.coroutines.flow.Flow

data class Suggestion(
    val title: String,
    val url: String,
    val bookmark: Boolean
)

class LibraryRepository(
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao
) {
    val bookmarks: Flow<List<Bookmark>> = bookmarkDao.observeAll()
    val history: Flow<List<HistoryEntry>> = historyDao.observeAll()

    fun searchBookmarks(query: String): Flow<List<Bookmark>> =
        bookmarkDao.search("%${query.trim()}%")

    fun searchHistory(query: String): Flow<List<HistoryEntry>> =
        historyDao.search("%${query.trim()}%")

    suspend fun recordVisit(url: String, title: String) {
        if (!url.startsWith("http", true)) return
        val existing = historyDao.findByUrl(url)
        if (existing == null) {
            historyDao.insert(HistoryEntry(title = title.ifBlank { url }, url = url))
        } else {
            historyDao.update(
                existing.copy(
                    title = title.ifBlank { existing.title },
                    visitedAt = System.currentTimeMillis(),
                    visitCount = existing.visitCount + 1
                )
            )
        }
    }

    suspend fun clearHistory(before: Long?) {
        if (before == null) historyDao.clear() else historyDao.deleteBefore(before)
    }

    suspend fun deleteHistory(id: Long) = historyDao.deleteById(id)

    suspend fun addBookmark(title: String, url: String, folder: String = "") {
        bookmarkDao.insert(Bookmark(title = title.ifBlank { url }, url = url, folder = folder.trim()))
    }

    suspend fun updateBookmark(bookmark: Bookmark) = bookmarkDao.update(bookmark)
    suspend fun deleteBookmark(bookmark: Bookmark) = bookmarkDao.delete(bookmark)
    suspend fun folders(): List<String> = bookmarkDao.folders().filter { it.isNotBlank() }.sorted()
    suspend fun renameFolder(oldName: String, newName: String) = bookmarkDao.renameFolder(oldName, newName)

    suspend fun suggest(query: String): List<Suggestion> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val like = "%$trimmed%"
        val bookmarks = bookmarkDao.searchOnce(like)
        val history = historyDao.searchOnce(like)
        val result = LinkedHashMap<String, Suggestion>()
        bookmarks.forEach { result[it.url] = Suggestion(it.title, it.url, true) }
        history.forEach { if (!result.containsKey(it.url)) result[it.url] = Suggestion(it.title, it.url, false) }
        return result.values.take(10)
    }

    suspend fun exportHtml(): String {
        val all = bookmarkDao.all()
        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        sb.appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        sb.appendLine("<TITLE>Bookmarks</TITLE>")
        sb.appendLine("<H1>Bookmarks</H1>")
        sb.appendLine("<DL><p>")
        all.groupBy { it.folder }.forEach { (folder, items) ->
            if (folder.isNotBlank()) {
                sb.appendLine("<DT><H3>${escapeHtml(folder)}</H3>")
                sb.appendLine("<DL><p>")
            }
            items.forEach { bookmark ->
                sb.appendLine(
                    "<DT><A HREF=\"${escapeHtml(bookmark.url)}\" ADD_DATE=\"${bookmark.createdAt / 1000}\">" +
                        "${escapeHtml(bookmark.title)}</A>"
                )
            }
            if (folder.isNotBlank()) sb.appendLine("</DL><p>")
        }
        sb.appendLine("</DL><p>")
        return sb.toString()
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    suspend fun importHtml(html: String): Int {
        var count = 0
        val folderRegex = Regex("<H3[^>]*>(.*?)</H3>", RegexOption.IGNORE_CASE)
        val anchorRegex = Regex("<A[^>]*HREF=\"([^\"]+)\"[^>]*>(.*?)</A>", RegexOption.IGNORE_CASE)
        var folder = ""
        var index = 0
        val folderMatches = folderRegex.findAll(html).associateBy { it.range.first }
        while (index < html.length) {
            val nextAnchor = anchorRegex.find(html, index)
            val nextFolder = folderMatches.keys.filter { it >= index }.minOrNull()
            if (nextFolder != null && (nextAnchor == null || nextFolder < nextAnchor.range.first)) {
                folder = folderMatches[nextFolder]?.groupValues?.getOrNull(1)?.trim().orEmpty()
                index = nextFolder + 1
                continue
            }
            if (nextAnchor == null) break
            val href = nextAnchor.groupValues[1]
            val title = nextAnchor.groupValues[2].replace(Regex("<[^>]+>"), "").trim()
            if (href.startsWith("http", true)) {
                bookmarkDao.insert(Bookmark(title = title.ifBlank { href }, url = href, folder = folder))
                count++
            }
            index = nextAnchor.range.last + 1
        }
        return count
    }
}
