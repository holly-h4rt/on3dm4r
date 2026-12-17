package com.on3dmr.app.downloader

import android.content.Context
import android.webkit.CookieManager
import com.on3dmr.app.data.db.DownloadDao
import com.on3dmr.app.data.db.DownloadTask
import com.on3dmr.app.data.net.DEFAULT_USER_AGENT
import com.on3dmr.app.data.net.DownloadSpec
import com.on3dmr.app.data.net.HlsKey
import com.on3dmr.app.data.net.HlsSegment
import com.on3dmr.app.data.net.StreamProbe
import com.on3dmr.app.data.net.StreamType
import com.on3dmr.app.data.prefs.AppSettings
import com.on3dmr.app.data.repo.DownloadDirs
import com.on3dmr.app.util.mimeFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

class StreamDownloader(
    private val context: Context,
    private val client: OkHttpClient,
    private val downloadDao: DownloadDao,
    private val speedLimiter: SpeedLimiter,
    private val settings: () -> AppSettings
) {

    suspend fun download(task: DownloadTask) = withContext(Dispatchers.IO) {
        when (StreamType.from(task.streamType)) {
            StreamType.HLS -> downloadHls(task)
            StreamType.DASH -> downloadDash(task)
            StreamType.FILE -> throw IOException("Not a stream task")
        }
    }

    private suspend fun downloadHls(task: DownloadTask) {
        val playlist = StreamProbe.loadHls(client, specFor(task))
        if (playlist.segments.isEmpty()) throw IOException("HLS playlist has no media segments")

        val state = openPart(task)
        var index = state.index
        var downloaded = state.downloaded
        var speed = 0L
        var sampleBytes = downloaded
        var sampleTime = System.currentTimeMillis()

        try {
            if (index == 0) {
                playlist.initSegment?.let { init ->
                    val bytes = fetchHlsSegment(task, init)
                    state.file.seek(downloaded)
                    state.file.write(bytes)
                    downloaded += bytes.size
                }
            }

            for (i in index until playlist.segments.size) {
                coroutineContext.ensureActive()
                val segment = playlist.segments[i]
                var bytes = fetchHlsSegment(task, segment)
                playlist.keys[i]?.let { key ->
                    bytes = decrypt(bytes, key, segment, task)
                }
                state.file.seek(downloaded)
                state.file.write(bytes)
                downloaded += bytes.size
                index = i + 1

                val now = System.currentTimeMillis()
                if (now - sampleTime >= 400) {
                    speed = ((downloaded - sampleBytes) * 1000L / (now - sampleTime)).coerceAtLeast(0L)
                    sampleBytes = downloaded
                    sampleTime = now
                }
                persist(task, downloaded, index, speed, task.totalBytes)
            }
            state.file.close()
            finalize(task, downloaded)
        } finally {
            runCatching { state.file.close() }
        }
    }

    private suspend fun downloadDash(task: DownloadTask) {
        val meta = runCatching { JSONObject(task.streamMeta ?: "{}") }.getOrElse { JSONObject() }
        val representationId = meta.optString("representationId")
        if (representationId.isBlank()) throw IOException("Missing DASH representation")
        val representation = StreamProbe.loadDash(client, specFor(task), representationId)
        if (representation.drm) throw IOException("DRM-protected DASH streams are not supported")
        if (representation.segments.isEmpty()) throw IOException("DASH representation has no media segments")

        val state = openPart(task)
        var index = state.index
        var downloaded = state.downloaded
        var speed = 0L
        var sampleBytes = downloaded
        var sampleTime = System.currentTimeMillis()
        val total = task.totalBytes.takeIf { it > 0 }
            ?: representation.bandwidth?.let { bw ->
                representation.durationSeconds?.let { duration -> bw * duration / 8 }
            }?.takeIf { it > 0 }

        if (total != null && total != task.totalBytes) downloadDao.updateTotal(task.id, total)

        try {
            if (index == 0) {
                representation.initUrl?.let { initUrl ->
                    val bytes = fetch(task, initUrl, null).bytes
                    state.file.seek(downloaded)
                    state.file.write(bytes)
                    downloaded += bytes.size
                }
            }

            for (i in index until representation.segments.size) {
                coroutineContext.ensureActive()
                val segment = representation.segments[i]
                val fetched = fetch(task, segment.url, segment.range?.let { "bytes=$it" })
                val bytes = if (segment.range != null && fetched.code == 200) {
                    sliceRange(fetched.bytes, segment.range)
                } else {
                    fetched.bytes
                }
                state.file.seek(downloaded)
                state.file.write(bytes)
                downloaded += bytes.size
                index = i + 1

                val now = System.currentTimeMillis()
                if (now - sampleTime >= 400) {
                    speed = ((downloaded - sampleBytes) * 1000L / (now - sampleTime)).coerceAtLeast(0L)
                    sampleBytes = downloaded
                    sampleTime = now
                }
                persist(task, downloaded, index, speed, total ?: -1L)
            }
            state.file.close()
            finalize(task, downloaded)
        } finally {
            runCatching { state.file.close() }
        }
    }

    private suspend fun fetchHlsSegment(task: DownloadTask, segment: HlsSegment): ByteArray {
        val range = parseHlsRange(segment.range)
        val fetched = fetch(task, segment.url, range?.header)
        return if (range != null && fetched.code == 200) {
            val start = range.offset.toInt().coerceAtLeast(0)
            val end = (start + range.length).toInt().coerceAtMost(fetched.bytes.size)
            if (start >= fetched.bytes.size) throw IOException("HLS byte range outside response")
            fetched.bytes.copyOfRange(start, end)
        } else {
            fetched.bytes
        }
    }

    private suspend fun fetch(task: DownloadTask, url: String, rangeHeader: String?): Fetched {
        val builder = Request.Builder().url(url).get()
        builder.header("User-Agent", task.userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT)
        builder.header("Accept", "*/*")
        builder.header("Accept-Encoding", "identity")
        task.referer?.takeIf { it.isNotBlank() }?.let { builder.header("Referer", it) }
        (CookieManager.getInstance().getCookie(url) ?: task.cookies)
            ?.takeIf { it.isNotBlank() }
            ?.let { builder.header("Cookie", it) }
        rangeHeader?.let { builder.header("Range", it) }

        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            val body = response.body ?: throw IOException("Empty response")
            val output = ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    speedLimiter.acquire(read)
                    output.write(buffer, 0, read)
                }
            }
            return Fetched(response.code, output.toByteArray())
        }
    }

    private suspend fun decrypt(
        bytes: ByteArray,
        key: HlsKey,
        segment: HlsSegment,
        task: DownloadTask
    ): ByteArray {
        if (!key.method.equals("AES-128", true)) {
            throw IOException("Unsupported HLS encryption: ${key.method}")
        }
        val uri = key.uri ?: throw IOException("HLS key URI is missing")
        val keyBytes = keyCache[uri] ?: fetch(task, uri, null).bytes.also { keyCache[uri] = it }
        if (keyBytes.size != 16) throw IOException("Invalid HLS AES key length")
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(parseIv(key.iv, segment.sequence))
        )
        return cipher.doFinal(bytes)
    }

    private fun parseIv(value: String?, sequence: Long): ByteArray {
        if (!value.isNullOrBlank() && value.startsWith("0x", true)) {
            val hex = value.substring(2).padStart(32, '0').takeLast(32)
            return ByteArray(16) { index ->
                hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
        }
        return ByteArray(16).also { iv ->
            for (index in 0..7) {
                iv[15 - index] = ((sequence shr (8 * index)) and 0xFF).toByte()
            }
        }
    }

    private fun openPart(task: DownloadTask): PartState {
        val dir = partsDir(task.id).apply { mkdirs() }
        val file = File(dir, "stream.part")
        val raf = RandomAccessFile(file, "rw")
        val persisted = task.downloadedBytes
        val index = task.streamIndex
        val resumable = index > 0 && persisted > 0 && raf.length() >= persisted
        return if (resumable) {
            raf.setLength(persisted)
            raf.seek(persisted)
            PartState(raf, index, persisted)
        } else {
            raf.setLength(0)
            raf.seek(0)
            PartState(raf, 0, 0)
        }
    }

    private suspend fun persist(
        task: DownloadTask,
        downloaded: Long,
        index: Int,
        speed: Long,
        total: Long
    ) {
        downloadDao.updateStreamProgress(
            task.id,
            downloaded,
            speed,
            total,
            index,
            System.currentTimeMillis()
        )
    }

    private suspend fun finalize(task: DownloadTask, downloaded: Long) {
        if (downloadDao.get(task.id)?.state != com.on3dmr.app.data.db.DownloadState.RUNNING) {
            throw CancellationException("Canceled")
        }
        val part = File(partsDir(task.id), "stream.part")
        if (!part.exists()) throw IOException("Missing stream part")
        val destinationDir = File(
            task.dirPath ?: DownloadDirs.root(context, settings().downloadSubdir).absolutePath
        )
        val published = FilePublisher.publish(
            context,
            part,
            task.fileName,
            task.mimeType ?: mimeFor(task.fileName),
            task.category,
            destinationDir
        )
        val updated = downloadDao.markCompleted(
            task.id,
            downloaded,
            published.path,
            published.mediaUri,
            System.currentTimeMillis()
        )
        if (updated == 0) throw CancellationException("Canceled")
        part.delete()
        partsDir(task.id).deleteRecursively()
    }

    private fun specFor(task: DownloadTask): DownloadSpec = DownloadSpec(
        url = task.url,
        referer = task.referer,
        userAgent = task.userAgent,
        cookies = task.cookies
    )

    private fun parseHlsRange(raw: String?): HlsRange? {
        if (raw.isNullOrBlank()) return null
        val length = raw.substringBefore('@').trim().toLongOrNull() ?: return null
        val offset = raw.substringAfter('@', "0").trim().toLongOrNull() ?: 0L
        return HlsRange("bytes=$offset-${offset + length - 1}", offset, length)
    }

    private fun sliceRange(bytes: ByteArray, raw: String): ByteArray {
        val start = raw.substringBefore('-').trim().toIntOrNull() ?: 0
        val end = raw.substringAfter('-', "").trim().toIntOrNull()?.plus(1) ?: bytes.size
        if (start >= bytes.size) return ByteArray(0)
        return bytes.copyOfRange(start, end.coerceAtMost(bytes.size))
    }

    private fun partsDir(taskId: Long): File = File(context.cacheDir, "on3dmr_parts/$taskId")

    private data class Fetched(val code: Int, val bytes: ByteArray)
    private data class HlsRange(val header: String, val offset: Long, val length: Long)
    private data class PartState(val file: RandomAccessFile, val index: Int, val downloaded: Long)

    private val keyCache = mutableMapOf<String, ByteArray>()

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
    }
}
