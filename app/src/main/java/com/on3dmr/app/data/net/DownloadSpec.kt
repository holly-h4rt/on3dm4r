package com.on3dmr.app.data.net

data class DownloadSpec(
    val url: String,
    val fileName: String? = null,
    val mimeType: String? = null,
    val referer: String? = null,
    val userAgent: String? = null,
    val cookies: String? = null,
    val extraHeaders: Map<String, String> = emptyMap(),
    val wifiOnly: Boolean = false,
    val streamType: StreamType = StreamType.FILE,
    val streamMeta: String? = null,
    val totalBytes: Long? = null
)

data class ProbeResult(
    val resolvedUrl: String,
    val totalBytes: Long,
    val supportsRanges: Boolean,
    val mimeType: String?,
    val fileName: String?,
    val finalUrl: String
)
