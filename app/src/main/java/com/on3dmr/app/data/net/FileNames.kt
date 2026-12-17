package com.on3dmr.app.data.net

import java.io.File
import java.net.URLDecoder
import java.util.Locale

object FileNames {
    private val UTF8_NAME = Regex("filename\\*\\s*=\\s*UTF-8''([^;]+)", RegexOption.IGNORE_CASE)
    private val PLAIN_NAME = Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)

    fun fromContentDisposition(value: String?): String? {
        if (value.isNullOrBlank()) return null
        UTF8_NAME.find(value)?.groupValues?.getOrNull(1)?.let { raw ->
            return runCatching { URLDecoder.decode(raw.trim(), "UTF-8") }.getOrNull()
        }
        PLAIN_NAME.find(value)?.groupValues?.getOrNull(1)?.let { raw ->
            return runCatching { URLDecoder.decode(raw.trim(), "UTF-8") }.getOrNull()
        }
        return null
    }

    fun fromUrl(url: String): String? {
        val withoutQuery = url.substringBefore('#').substringBefore('?')
        val last = withoutQuery.substringAfterLast('/')
        if (last.isBlank()) return null
        return runCatching { URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
    }

    fun sanitize(name: String): String {
        val cleaned = name
            .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
            .trim()
            .trimEnd('.')
            .take(180)
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "download" else cleaned
    }

    fun unique(dir: File, name: String): String {
        val safe = sanitize(name)
        if (!File(dir, safe).exists()) return safe
        val dot = safe.lastIndexOf('.')
        val base = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        var i = 1
        while (true) {
            val candidate = "$base ($i)$ext"
            if (!File(dir, candidate).exists()) return candidate
            i++
        }
    }

    fun baseName(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    fun extension(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.US)
}
