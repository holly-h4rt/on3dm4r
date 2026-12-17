package com.on3dmr.app.data.net

enum class StreamType {
    FILE,
    HLS,
    DASH;

    companion object {
        fun from(value: String?): StreamType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: FILE

        fun detect(url: String): StreamType? {
            val lower = url.lowercase()
            return when {
                lower.contains(".m3u8") ||
                    lower.contains("format=m3u8") ||
                    lower.contains("type=m3u8") ||
                    lower.contains("mimetype=application/vnd.apple.mpegurl") -> HLS
                lower.contains(".mpd") ||
                    lower.contains("format=mpd") ||
                    lower.contains("type=mpd") ||
                    lower.contains("mimetype=application/dash+xml") -> DASH
                else -> null
            }
        }
    }
}
