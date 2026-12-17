package com.on3dmr.app.util

import java.util.Locale

enum class MediaCategory(val folder: String, val label: String) {
    VIDEO("videos", "Video"),
    MUSIC("music", "Music"),
    IMAGES("images", "Image"),
    DOCUMENTS("documents", "Document"),
    APPS("apks", "App"),
    ARCHIVES("archives", "Archive"),
    OTHER("other", "File")
}

private val VIDEO = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "m4v", "3gp", "ts", "mpg", "mpeg", "wmv", "ogv")
private val AUDIO = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "m4b")
private val IMAGE = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "avif")
private val DOCUMENT = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "mobi", "csv", "rtf")
private val APP = setOf("apk", "apks", "xapk", "aab", "ipa")
private val ARCHIVE = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso")

fun extensionOf(fileName: String): String =
    fileName.substringAfterLast('.', "").lowercase(Locale.US)

fun categoryFor(fileName: String, mimeType: String?): MediaCategory {
    val ext = extensionOf(fileName)
    val mime = mimeType?.lowercase(Locale.US).orEmpty()
    return when {
        ext in VIDEO || mime.startsWith("video/") -> MediaCategory.VIDEO
        ext in AUDIO || mime.startsWith("audio/") -> MediaCategory.MUSIC
        ext in IMAGE || mime.startsWith("image/") -> MediaCategory.IMAGES
        ext in APP -> MediaCategory.APPS
        ext in ARCHIVE -> MediaCategory.ARCHIVES
        ext in DOCUMENT || mime.startsWith("text/") || mime.contains("pdf") || mime.contains("word") ||
            mime.contains("excel") || mime.contains("powerpoint") -> MediaCategory.DOCUMENTS
        else -> MediaCategory.OTHER
    }
}

fun categoryByFolder(folder: String): MediaCategory =
    MediaCategory.entries.firstOrNull { it.folder == folder } ?: MediaCategory.OTHER

fun mimeFor(fileName: String): String {
    val ext = extensionOf(fileName)
    return when (ext) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "flv" -> "video/x-flv"
        "3gp" -> "video/3gpp"
        "ts" -> "video/mp2t"
        "mpg", "mpeg" -> "video/mpeg"
        "wmv" -> "video/x-ms-wmv"
        "mp3" -> "audio/mpeg"
        "m4a", "m4b" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "ogg", "opus" -> "audio/ogg"
        "wma" -> "audio/x-ms-wma"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        "heic" -> "image/heic"
        "avif" -> "image/avif"
        "pdf" -> "application/pdf"
        "apk", "apks", "xapk" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        "tar" -> "application/x-tar"
        "gz" -> "application/gzip"
        "iso" -> "application/x-iso9660-image"
        "txt" -> "text/plain"
        "html", "htm" -> "text/html"
        "json" -> "application/json"
        "xml" -> "application/xml"
        "epub" -> "application/epub+zip"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        else -> "application/octet-stream"
    }
}

private val DOWNLOADABLE = VIDEO + AUDIO + IMAGE + DOCUMENT + APP + ARCHIVE +
    setOf("m3u8", "mpd", "torrent", "exe", "msi", "dmg", "deb", "rpm")

fun isDownloadableExtension(ext: String): Boolean = ext.lowercase(Locale.US) in DOWNLOADABLE

fun isDownloadableUrl(url: String): Boolean {
    val path = url.substringBefore('#').substringBefore('?')
    val ext = path.substringAfterLast('/', "").substringAfterLast('.', "").lowercase(Locale.US)
    return ext.isNotEmpty() && isDownloadableExtension(ext)
}
