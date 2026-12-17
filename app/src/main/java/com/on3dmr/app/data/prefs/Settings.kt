package com.on3dmr.app.data.prefs

import java.net.URLEncoder

enum class SearchEngine(val label: String, private val template: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s");

    fun searchUrl(query: String): String = template.format(URLEncoder.encode(query, "UTF-8"))
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class AppSettings(
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val homepage: String = "https://duckduckgo.com/",
    val desktopMode: Boolean = false,
    val adBlock: Boolean = true,
    val incognitoDefault: Boolean = false,
    val clearOnExit: Boolean = false,
    val captureMedia: Boolean = true,
    val maxConcurrent: Int = 3,
    val segments: Int = 8,
    val speedLimitKbps: Int = 0,
    val wifiOnly: Boolean = false,
    val downloadSubdir: String = "",
    val notifications: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM
)
