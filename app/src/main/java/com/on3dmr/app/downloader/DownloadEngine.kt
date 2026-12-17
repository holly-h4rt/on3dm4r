package com.on3dmr.app.downloader

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import com.on3dmr.app.data.db.DownloadDao
import com.on3dmr.app.data.db.DownloadSegment
import com.on3dmr.app.data.db.DownloadState
import com.on3dmr.app.data.db.DownloadTask
import com.on3dmr.app.data.db.SegmentDao
import com.on3dmr.app.data.net.DEFAULT_USER_AGENT
import com.on3dmr.app.data.net.DownloadSpec
import com.on3dmr.app.data.net.FileNames
import com.on3dmr.app.data.net.MediaProbe
import com.on3dmr.app.data.net.ProbeResult
import com.on3dmr.app.data.net.StreamType
import com.on3dmr.app.data.prefs.AppSettings
import com.on3dmr.app.data.prefs.SettingsRepository
import com.on3dmr.app.data.repo.DownloadDirs
import com.on3dmr.app.util.categoryFor
import com.on3dmr.app.util.mimeFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.coroutines.coroutineContext
import kotlin.math.min

class DownloadEngine(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val segmentDao: SegmentDao,
    private val settingsRepository: SettingsRepository,
    private val client: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val meters = ConcurrentHashMap<Long, SpeedMeter>()
    private val attempts = ConcurrentHashMap<Long, Int>()
    private val pumpMutex = Mutex()
    private val speedLimiter = SpeedLimiter()

    @Volatile
    private var settings = AppSettings()

    init {
        scope.launch {
            settingsRepository.settings.collect { current ->
                settings = current
                speedLimiter.limitBytesPerSec = current.speedLimitKbps * 1024L
            }
        }
        scope.launch { recoverInterrupted() }
        registerNetworkCallback()
    }

    private suspend fun recoverInterrupted() {
        downloadDao.byState(DownloadState.RUNNING).forEach { task ->
            downloadDao.setState(task.id, DownloadState.PAUSED, null)
        }
    }

    private fun registerNetworkCallback() {
        runCatching {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    pump()
                }
            })
        }
    }

    suspend fun enqueue(spec: DownloadSpec): Long = withContext(Dispatchers.IO) {
        val current = settingsRepository.settings.first()
        val isStream = spec.streamType != StreamType.FILE
        val probe = if (isStream) {
            ProbeResult(spec.url, spec.totalBytes ?: -1L, false, spec.mimeType, spec.fileName, spec.url)
        } else {
            runCatching { MediaProbe.probe(client, spec) }.getOrElse {
                ProbeResult(spec.url, -1L, false, spec.mimeType, spec.fileName, spec.url)
            }
        }
        val rawName = spec.fileName ?: probe.fileName ?: FileNames.fromUrl(probe.finalUrl) ?: "download"
        val fileName = FileNames.sanitize(rawName)
        val mimeType = probe.mimeType ?: spec.mimeType
        val category = categoryFor(fileName, mimeType)
        val root = DownloadDirs.root(context, current.downloadSubdir)
        val categoryDir = File(root, category.folder).apply { mkdirs() }
        val uniqueName = FileNames.unique(categoryDir, fileName)
        val task = DownloadTask(
            url = spec.url,
            fileName = uniqueName,
            mimeType = mimeType,
            dirPath = categoryDir.absolutePath,
            totalBytes = spec.totalBytes ?: probe.totalBytes,
            state = DownloadState.QUEUED,
            supportsRanges = !isStream && probe.supportsRanges,
            category = category.folder,
            headersJson = encodeHeaders(spec.extraHeaders),
            cookies = spec.cookies,
            userAgent = spec.userAgent,
            referer = spec.referer,
            streamType = spec.streamType.name,
            streamMeta = spec.streamMeta,
            streamIndex = 0,
            wifiOnly = spec.wifiOnly
        )
        val id = downloadDao.insert(task)
        val segmentCount = if (!isStream && probe.supportsRanges && probe.totalBytes >= MIN_MULTI_PART_BYTES && current.segments > 1) {
            min(current.segments, MAX_SEGMENTS)
        } else {
            1
        }
        segmentDao.upsertAll(buildSegments(id, spec.totalBytes ?: probe.totalBytes, segmentCount))
        downloadDao.updateSegmentCount(id, segmentCount)
        DownloadScheduler.ensureRunning(context)
        pump()
        id
    }

    fun pump() {
        scope.launch {
            pumpMutex.withLock {
                val limit = settings.maxConcurrent.coerceIn(1, 8)
                var slots = limit - jobs.values.count { it.isActive }
                if (slots <= 0) return@withLock
                val queued = downloadDao.byState(DownloadState.QUEUED)
                for (task in queued) {
                    if (slots <= 0) break
                    if (!canStartNow(task)) continue
                    start(task)
                    slots--
                }
            }
        }
    }

    private fun start(task: DownloadTask) {
        if (jobs[task.id]?.isActive == true) return
        val job = scope.launch {
            var failed = false
            try {
                downloadDao.setState(task.id, DownloadState.RUNNING, null)
                meters[task.id] = SpeedMeter()
                runTask(task)
                attempts.remove(task.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed = true
                val attempt = (attempts[task.id] ?: 0) + 1
                attempts[task.id] = attempt
                val shouldRetry = error is IOException && attempt <= MAX_RETRIES &&
                    downloadDao.get(task.id)?.state == DownloadState.RUNNING
                if (shouldRetry) {
                    downloadDao.setState(task.id, DownloadState.QUEUED, error.message)
                    scope.launch {
                        delay(2000L * attempt)
                        pump()
                    }
                } else {
                    downloadDao.setState(task.id, DownloadState.FAILED, error.message ?: error.javaClass.simpleName)
                }
            } finally {
                jobs.remove(task.id)
                meters.remove(task.id)
                if (!failed) {
                    val latest = downloadDao.get(task.id)
                    if (latest != null && latest.state == DownloadState.RUNNING) {
                        downloadDao.setState(latest.id, DownloadState.FAILED, "Interrupted")
                    }
                }
                pump()
            }
        }
        jobs[task.id] = job
    }

    private suspend fun runTask(task: DownloadTask) {
        if (StreamType.from(task.streamType) != StreamType.FILE) {
            StreamDownloader(context, client, downloadDao, speedLimiter) { settings }.download(task)
            return
        }
        val segments = segmentDao.getForTask(task.id)
        val parts = partsDir(task.id).apply { mkdirs() }
        if (segments.size <= 1) {
            downloadSingle(task, segments.firstOrNull(), parts)
        } else {
            downloadParallel(task, segments, parts)
        }
        finalize(task)
    }

    private suspend fun downloadSingle(task: DownloadTask, segment: DownloadSegment?, dir: File) {
        val part = File(dir, "part_0")
        var start = segment?.downloaded ?: 0L
        if (start > 0 && (!part.exists() || part.length() < start)) {
            start = 0
            segmentDao.updateProgress(task.id, 0, 0)
        }
        val builder = Request.Builder().url(task.url).get()
        applyTaskHeaders(builder, task)
        if (start > 0) builder.header("Range", "bytes=$start-")

        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty response body")
            val total = if (task.totalBytes > 0) task.totalBytes else body.contentLength()
            if (total > 0 && total != task.totalBytes) downloadDao.updateTotal(task.id, total)
            var offset = start
            if (response.code == 200 && start > 0) offset = 0
            RandomAccessFile(part, "rw").use { raf ->
                raf.setLength(offset)
                raf.seek(offset)
                var downloaded = offset
                var lastPersist = 0L
                val meter = meters.getOrPut(task.id) { SpeedMeter() }
                var lastSpeed = 0L
                body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        speedLimiter.acquire(read)
                        raf.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastPersist > 400) {
                            val sample = meter.sample(downloaded)
                            if (sample >= 0) lastSpeed = sample
                            downloadDao.updateProgress(task.id, downloaded, lastSpeed, total, now)
                            segmentDao.updateProgress(task.id, 0, downloaded)
                            lastPersist = now
                        }
                    }
                }
                downloadDao.updateProgress(task.id, downloaded, 0, if (total > 0) total else downloaded, System.currentTimeMillis())
                segmentDao.updateProgress(task.id, 0, downloaded)
            }
        }
    }

    private suspend fun downloadParallel(task: DownloadTask, segments: List<DownloadSegment>, dir: File) = coroutineScope {
        val totals = AtomicLongArray(segments.size)
        segments.forEach { totals.set(it.idx, it.downloaded) }
        val meter = meters.getOrPut(task.id) { SpeedMeter() }
        var lastSpeed = 0L
        val progressJob = launch {
            while (isActive) {
                delay(500)
                val downloaded = (0 until totals.length()).sumOf { totals.get(it) }
                val sample = meter.sample(downloaded)
                if (sample >= 0) lastSpeed = sample
                downloadDao.updateProgress(task.id, downloaded, lastSpeed, task.totalBytes, System.currentTimeMillis())
            }
        }
        try {
            segments.map { segment ->
                async(Dispatchers.IO) { downloadSegment(task, segment, dir, totals) }
            }.awaitAll()
        } finally {
            progressJob.cancelAndJoin()
        }
    }

    private suspend fun downloadSegment(
        task: DownloadTask,
        segment: DownloadSegment,
        dir: File,
        totals: AtomicLongArray
    ) {
        var already = segment.downloaded
        val part = File(dir, "part_${segment.idx}")
        if (already > 0 && (!part.exists() || part.length() < already)) {
            already = 0
            segmentDao.updateProgress(task.id, segment.idx, 0)
        }
        if (segment.end >= 0 && already >= segment.length) {
            if (part.exists() && part.length() >= segment.length) {
                totals.set(segment.idx, already)
                return
            }
            already = 0
            segmentDao.updateProgress(task.id, segment.idx, 0)
        }
        val rangeStart = segment.start + already
        val rangeEnd = if (segment.end >= 0) segment.end else Long.MAX_VALUE
        val builder = Request.Builder().url(task.url).get()
        applyTaskHeaders(builder, task)
        builder.header("Range", "bytes=$rangeStart-$rangeEnd")

        client.newCall(builder.build()).execute().use { response ->
            if (response.code != 206 && !(response.code == 200 && rangeStart == 0L)) {
                throw IOException("HTTP ${response.code}")
            }
            if (response.code == 200 && rangeStart > 0L) {
                throw IOException("Server ignored range request")
            }
            val body = response.body ?: throw IOException("Empty response body")
            RandomAccessFile(part, "rw").use { raf ->
                raf.setLength(already)
                raf.seek(already)
                var written = already
                var lastPersist = 0L
                body.byteStream().use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        speedLimiter.acquire(read)
                        raf.write(buffer, 0, read)
                        written += read
                        totals.set(segment.idx, written)
                        val now = System.currentTimeMillis()
                        if (now - lastPersist > 700) {
                            segmentDao.updateProgress(task.id, segment.idx, written)
                            lastPersist = now
                        }
                    }
                }
                segmentDao.updateProgress(task.id, segment.idx, written)
                totals.set(segment.idx, written)
            }
        }
    }

    private suspend fun finalize(task: DownloadTask) {
        if (downloadDao.get(task.id)?.state != DownloadState.RUNNING) throw CancellationException("Canceled")
        val segments = segmentDao.getForTask(task.id)
        val parts = partsDir(task.id)
        val merged = File(mergeDir(), "${task.id}.download")
        merged.parentFile?.mkdirs()
        var total = 0L
        merged.outputStream().buffered().use { output ->
            for (segment in segments.sortedBy { it.idx }) {
                val part = File(parts, "part_${segment.idx}")
                if (!part.exists()) throw IOException("Missing part ${segment.idx}")
                part.inputStream().use { input -> input.copyTo(output, BUFFER_SIZE) }
                total += part.length()
            }
        }
        if (task.totalBytes > 0 && total != task.totalBytes) {
            throw IOException("Size mismatch: got $total, expected ${task.totalBytes}")
        }
        if (downloadDao.get(task.id)?.state != DownloadState.RUNNING) throw CancellationException("Canceled")
        val destinationDir = File(task.dirPath ?: DownloadDirs.root(context, settings.downloadSubdir).absolutePath)
        val published = FilePublisher.publish(
            context,
            merged,
            task.fileName,
            task.mimeType ?: mimeFor(task.fileName),
            task.category,
            destinationDir
        )
        merged.delete()
        parts.deleteRecursively()
        val updated = downloadDao.markCompleted(task.id, total, published.path, published.mediaUri, System.currentTimeMillis())
        if (updated == 0) throw CancellationException("Canceled")
    }

    fun pause(id: Long) {
        scope.launch {
            downloadDao.setState(id, DownloadState.PAUSED, null)
            jobs[id]?.cancelAndJoin()
        }
    }

    fun resume(id: Long) {
        scope.launch {
            val task = downloadDao.get(id) ?: return@launch
            if (task.state == DownloadState.RUNNING || task.state == DownloadState.QUEUED) return@launch
            attempts.remove(id)
            if (segmentDao.getForTask(id).isEmpty()) {
                segmentDao.upsertAll(buildSegments(id, task.totalBytes, 1))
            }
            downloadDao.setState(id, DownloadState.QUEUED, null)
            DownloadScheduler.ensureRunning(context)
            pump()
        }
    }

    fun retry(id: Long) = resume(id)

    fun cancel(id: Long) {
        scope.launch {
            downloadDao.setState(id, DownloadState.CANCELED, null)
            jobs[id]?.cancelAndJoin()
            attempts.remove(id)
            partsDir(id).deleteRecursively()
            File(mergeDir(), "$id.download").delete()
            segmentDao.getForTask(id).forEach { segmentDao.updateProgress(id, it.idx, 0) }
            pump()
        }
    }

    suspend fun deleteTask(task: DownloadTask, deleteFile: Boolean) {
        downloadDao.setState(task.id, DownloadState.CANCELED, null)
        jobs[task.id]?.cancelAndJoin()
        if (deleteFile) {
            task.mediaUri?.let { uri ->
                runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }
            }
            task.filePath?.let { path -> runCatching { File(path).delete() } }
        }
        attempts.remove(task.id)
        partsDir(task.id).deleteRecursively()
        File(mergeDir(), "${task.id}.download").delete()
        segmentDao.deleteForTask(task.id)
        downloadDao.deleteById(task.id)
        pump()
    }

    private fun canStartNow(task: DownloadTask): Boolean {
        val current = settings
        if (!current.wifiOnly && !task.wifiOnly) return true
        return runCatching {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }.getOrDefault(false)
    }

    private fun buildSegments(taskId: Long, total: Long, count: Int): List<DownloadSegment> {
        if (total <= 0 || count <= 1) {
            return listOf(DownloadSegment(taskId, 0, 0, if (total > 0) total - 1 else -1, 0))
        }
        val chunk = total / count
        return (0 until count).map { index ->
            val start = index.toLong() * chunk
            val end = if (index == count - 1) total - 1 else start + chunk - 1
            DownloadSegment(taskId, index, start, end, 0)
        }
    }

    private fun applyTaskHeaders(builder: Request.Builder, task: DownloadTask) {
        builder.header("User-Agent", task.userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT)
        builder.header("Accept", "*/*")
        builder.header("Accept-Encoding", "identity")
        task.referer?.takeIf { it.isNotBlank() }?.let { builder.header("Referer", it) }
        task.cookies?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }
        decodeHeaders(task.headersJson).forEach { (key, value) -> builder.header(key, value) }
    }

    private fun encodeHeaders(headers: Map<String, String>): String? {
        if (headers.isEmpty()) return null
        return runCatching {
            val obj = JSONObject()
            headers.forEach { (key, value) -> obj.put(key, value) }
            obj.toString()
        }.getOrNull()
    }

    private fun decodeHeaders(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            buildMap {
                obj.keys().forEach { key -> put(key, obj.optString(key)) }
            }
        }.getOrDefault(emptyMap())
    }

    private fun partsDir(taskId: Long): File = File(context.cacheDir, "on3dmr_parts/$taskId")

    private fun mergeDir(): File = File(context.cacheDir, "on3dmr_merge").apply { mkdirs() }

    private class SpeedMeter {
        private var lastBytes = 0L
        private var lastTime = 0L

        fun sample(bytes: Long): Long {
            val now = System.currentTimeMillis()
            if (lastTime == 0L) {
                lastBytes = bytes
                lastTime = now
                return -1L
            }
            val elapsed = now - lastTime
            if (elapsed < 250) return -1L
            val speed = ((bytes - lastBytes) * 1000L / elapsed).coerceAtLeast(0L)
            lastBytes = bytes
            lastTime = now
            return speed
        }
    }

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
        private const val MIN_MULTI_PART_BYTES = 512L * 1024
        private const val MAX_SEGMENTS = 16
        private const val MAX_RETRIES = 2
    }
}
