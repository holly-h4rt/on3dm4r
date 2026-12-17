package com.on3dmr.app.browser

import android.webkit.WebView
import androidx.compose.runtime.mutableStateOf

class BrowserTab(
    val id: Long,
    val webView: WebView,
    val incognito: Boolean
) {
    val title = mutableStateOf("New tab")
    val url = mutableStateOf("")
    val progress = mutableStateOf(0)
    val loading = mutableStateOf(false)
    val canGoBack = mutableStateOf(false)
    val canGoForward = mutableStateOf(false)
}

data class SniffedMedia(
    val url: String,
    val pageUrl: String,
    val fileName: String?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val kind: String,
    val userAgent: String?,
    val cookies: String?,
    val streamType: String = "FILE",
    val resolution: String? = null,
    val durationSeconds: Long? = null,
    val segmentCount: Int? = null,
    val bandwidth: Long? = null,
    val streamMeta: String? = null,
    val audioOnly: Boolean = false
) {
    val key: String
        get() = if (streamMeta != null) {
            "$streamType|$url|$streamMeta"
        } else {
            "$streamType|$url|${if (audioOnly) "audio" else "video"}"
        }
    val displayName: String
        get() = fileName?.takeIf { it.isNotBlank() }
            ?: url.substringAfterLast('/').substringBefore('?').ifBlank { "media" }
}

data class JsDialogState(
    val message: String,
    val defaultValue: String?,
    val confirm: Boolean,
    val result: android.webkit.JsResult
)

data class LinkContextMenu(
    val linkUrl: String?,
    val imageUrl: String?,
    val text: String?
)
