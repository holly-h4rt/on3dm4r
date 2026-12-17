package com.on3dmr.app.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

object MediaProbe {

    fun applyHeaders(builder: Request.Builder, spec: DownloadSpec): Request.Builder {
        builder.header("User-Agent", spec.userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT)
        builder.header("Accept", "*/*")
        builder.header("Accept-Encoding", "identity")
        spec.referer?.takeIf { it.isNotBlank() }?.let { builder.header("Referer", it) }
        spec.cookies?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }
        spec.extraHeaders.forEach { (key, value) -> builder.header(key, value) }
        return builder
    }

    suspend fun probe(client: OkHttpClient, spec: DownloadSpec): ProbeResult = withContext(Dispatchers.IO) {
        val headRequest = applyHeaders(Request.Builder().url(spec.url).head(), spec).build()
        val head = runCatching { client.newCall(headRequest).execute() }.getOrNull()
        if (head != null) {
            head.use { response ->
                val total = response.header("Content-Length")?.toLongOrNull() ?: -1L
                val mime = response.header("Content-Type")?.substringBefore(';')?.trim()
                val name = FileNames.fromContentDisposition(response.header("Content-Disposition"))
                val ranges = response.header("Accept-Ranges")?.contains("bytes", true) == true && total > 0
                if (response.isSuccessful && total > 0) {
                    return@withContext ProbeResult(
                        resolvedUrl = spec.url,
                        totalBytes = total,
                        supportsRanges = ranges,
                        mimeType = mime ?: spec.mimeType,
                        fileName = name ?: spec.fileName,
                        finalUrl = response.request.url.toString()
                    )
                }
            }
        }

        val getRequest = applyHeaders(
            Request.Builder().url(spec.url).get().header("Range", "bytes=0-0"),
            spec
        ).build()
        client.newCall(getRequest).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val contentRange = response.header("Content-Range")
            val total = contentRange?.substringAfterLast('/')?.toLongOrNull()
                ?: response.header("Content-Length")?.toLongOrNull()?.takeIf { response.code == 206 }
                ?: -1L
            val mime = response.header("Content-Type")?.substringBefore(';')?.trim()
            val name = FileNames.fromContentDisposition(response.header("Content-Disposition"))
            val ranges = response.code == 206 && total > 0
            ProbeResult(
                resolvedUrl = spec.url,
                totalBytes = total,
                supportsRanges = ranges,
                mimeType = mime ?: spec.mimeType,
                fileName = name ?: spec.fileName,
                finalUrl = response.request.url.toString()
            )
        }
    }
}
