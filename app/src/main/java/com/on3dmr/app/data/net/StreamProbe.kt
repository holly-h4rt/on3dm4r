package com.on3dmr.app.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil

data class StreamVariant(
    val url: String,
    val type: StreamType,
    val fileName: String?,
    val mimeType: String?,
    val resolution: String?,
    val bandwidth: Long?,
    val durationSeconds: Long?,
    val segmentCount: Int?,
    val estimatedBytes: Long?,
    val audioOnly: Boolean = false,
    val streamMeta: String? = null
)

data class HlsSegment(val url: String, val range: String?, val sequence: Long)

data class HlsKey(val method: String, val uri: String?, val iv: String?)

data class HlsMediaPlaylist(
    val segments: List<HlsSegment>,
    val initSegment: HlsSegment?,
    val keys: Map<Int, HlsKey>,
    val durationSeconds: Long,
    val fmp4: Boolean,
    val endList: Boolean
)

data class DashSegment(val url: String, val range: String? = null)

data class DashRepresentation(
    val id: String,
    val mimeType: String?,
    val bandwidth: Long?,
    val width: Int?,
    val height: Int?,
    val audioOnly: Boolean,
    val durationSeconds: Long?,
    val initUrl: String?,
    val segments: List<DashSegment>,
    val drm: Boolean
)

object StreamProbe {

    suspend fun probe(client: OkHttpClient, spec: DownloadSpec, type: StreamType): List<StreamVariant> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (type) {
                    StreamType.HLS -> probeHls(client, spec)
                    StreamType.DASH -> probeDash(client, spec)
                    StreamType.FILE -> emptyList()
                }
            }.getOrDefault(emptyList())
        }

    suspend fun loadHls(client: OkHttpClient, spec: DownloadSpec): HlsMediaPlaylist =
        withContext(Dispatchers.IO) {
            val text = fetchText(client, spec)
            if (text.lineSequence().any { it.trimStart().startsWith("#EXT-X-STREAM-INF") }) {
                val best = parseMaster(text, spec.url)
                    .maxByOrNull { it.second["BANDWIDTH"]?.toLongOrNull() ?: 0L }
                    ?: throw IOException("No HLS variants found")
                parseHlsText(fetchText(client, spec.copy(url = best.first)), best.first)
            } else {
                parseHlsText(text, spec.url)
            }
        }

    suspend fun loadDash(
        client: OkHttpClient,
        spec: DownloadSpec,
        representationId: String
    ): DashRepresentation = withContext(Dispatchers.IO) {
        val text = fetchText(client, spec)
        parseDashText(text, spec.url)
            .firstOrNull { it.id == representationId }
            ?: throw IOException("DASH representation not found")
    }

    private fun probeHls(client: OkHttpClient, spec: DownloadSpec): List<StreamVariant> {
        val text = fetchText(client, spec)
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.startsWith("#EXT-X-STREAM-INF") }) {
            val media = parseHlsText(text, spec.url)
            val ext = if (media.fmp4) "mp4" else "ts"
            val stem = spec.url.substringAfterLast('/').substringBefore('?').substringBeforeLast('.')
                .ifBlank { "stream" }
            return listOf(
                StreamVariant(
                    url = spec.url,
                    type = StreamType.HLS,
                    fileName = FileNames.sanitize("HLS_$stem.$ext"),
                    mimeType = if (media.fmp4) "video/mp4" else "video/mp2t",
                    resolution = null,
                    bandwidth = null,
                    durationSeconds = media.durationSeconds.takeIf { it > 0 },
                    segmentCount = media.segments.size,
                    estimatedBytes = null
                )
            )
        }

        val variants = parseMaster(text, spec.url)
            .sortedByDescending { it.second["BANDWIDTH"]?.toLongOrNull() ?: 0L }
            .take(4)
        val videoVariants = variants.map { (variantUrl, attrs) ->
            val media = runCatching {
                parseHlsText(fetchText(client, spec.copy(url = variantUrl)), variantUrl)
            }.getOrNull()
            val bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
            val resolution = attrs["RESOLUTION"]
            val height = resolution?.substringAfter('x', "")?.toIntOrNull()
            val fmp4 = media?.fmp4 == true
            val codecs = attrs["CODECS"].orEmpty().lowercase()
            val audioOnly = codecs.contains("mp4a") &&
                !codecs.contains("avc1") &&
                !codecs.contains("hvc1") &&
                !codecs.contains("hev1") &&
                !codecs.contains("vp09") &&
                !codecs.contains("av01")
            val ext = when {
                audioOnly && fmp4 -> "m4a"
                audioOnly -> "ts"
                fmp4 -> "mp4"
                else -> "ts"
            }
            val duration = media?.durationSeconds?.takeIf { it > 0 }
            val estimate = if (duration != null && bandwidth > 0) bandwidth * duration / 8 else null
            StreamVariant(
                url = variantUrl,
                type = StreamType.HLS,
                fileName = FileNames.sanitize(
                    if (audioOnly) "HLS_audio_${height ?: "track"}.$ext"
                    else "HLS_${height ?: "video"}.$ext"
                ),
                mimeType = when {
                    audioOnly && fmp4 -> "audio/mp4"
                    audioOnly -> "audio/mp2t"
                    fmp4 -> "video/mp4"
                    else -> "video/mp2t"
                },
                resolution = resolution,
                bandwidth = bandwidth.takeIf { it > 0 },
                durationSeconds = duration,
                segmentCount = media?.segments?.size,
                estimatedBytes = estimate,
                audioOnly = audioOnly
            )
        }
        val audioVariants = parseAudioRenditions(text, spec.url).take(1).map { (audioUrl, attrs) ->
            val media = runCatching {
                parseHlsText(fetchText(client, spec.copy(url = audioUrl)), audioUrl)
            }.getOrNull()
            val fmp4 = media?.fmp4 == true
            val ext = if (fmp4) "m4a" else "ts"
            val duration = media?.durationSeconds?.takeIf { it > 0 }
            val bandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
            StreamVariant(
                url = audioUrl,
                type = StreamType.HLS,
                fileName = FileNames.sanitize(
                    "HLS_audio_${attrs["NAME"] ?: attrs["LANGUAGE"] ?: "track"}.$ext"
                ),
                mimeType = if (fmp4) "audio/mp4" else "audio/mp2t",
                resolution = null,
                bandwidth = bandwidth.takeIf { it > 0 },
                durationSeconds = duration,
                segmentCount = media?.segments?.size,
                estimatedBytes = if (duration != null && bandwidth > 0) bandwidth * duration / 8 else null,
                audioOnly = true
            )
        }
        return videoVariants + audioVariants
    }

    internal fun parseAudioRenditions(
        text: String,
        baseUrl: String
    ): List<Pair<String, Map<String, String>>> {
        val result = mutableListOf<Pair<String, Map<String, String>>>()
        for (line in text.lines()) {
            val trimmed = line.trim()
            if (!trimmed.startsWith("#EXT-X-MEDIA:")) continue
            val attrs = parseAttributes(trimmed.substringAfter(':'))
            if (!attrs["TYPE"].equals("AUDIO", true)) continue
            val uri = attrs["URI"] ?: continue
            result += resolve(baseUrl, uri) to attrs
        }
        return result
    }

    private fun probeDash(client: OkHttpClient, spec: DownloadSpec): List<StreamVariant> {
        val text = fetchText(client, spec)
        val representations = parseDashText(text, spec.url)
        val videos = representations
            .filter { !it.audioOnly && !it.drm }
            .sortedByDescending { it.bandwidth ?: 0 }
            .take(3)
        val audios = representations
            .filter { it.audioOnly && !it.drm }
            .sortedByDescending { it.bandwidth ?: 0 }
            .take(1)
        return (videos + audios).map { rep ->
            val ext = if (rep.audioOnly) "m4a" else "mp4"
            val name = if (rep.audioOnly) {
                "DASH_audio_${rep.bandwidth ?: 0}.$ext"
            } else {
                "DASH_${rep.height ?: "video"}.$ext"
            }
            val meta = JSONObject()
                .put("representationId", rep.id)
                .put("audioOnly", rep.audioOnly)
                .toString()
            StreamVariant(
                url = spec.url,
                type = StreamType.DASH,
                fileName = FileNames.sanitize(name),
                mimeType = rep.mimeType ?: if (rep.audioOnly) "audio/mp4" else "video/mp4",
                resolution = if (rep.width != null && rep.height != null) "${rep.width}x${rep.height}" else null,
                bandwidth = rep.bandwidth,
                durationSeconds = rep.durationSeconds,
                segmentCount = rep.segments.size,
                estimatedBytes = if (rep.bandwidth != null && rep.durationSeconds != null) {
                    rep.bandwidth * rep.durationSeconds / 8
                } else {
                    null
                },
                audioOnly = rep.audioOnly,
                streamMeta = meta
            )
        }
    }

    internal fun parseMaster(text: String, baseUrl: String): List<Pair<String, Map<String, String>>> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<Pair<String, Map<String, String>>>()
        var i = 0
        while (i < lines.size) {
            if (lines[i].startsWith("#EXT-X-STREAM-INF:")) {
                val attrs = parseAttributes(lines[i].substringAfter(':'))
                var j = i + 1
                while (j < lines.size && lines[j].startsWith("#")) j++
                if (j < lines.size) result += resolve(baseUrl, lines[j]) to attrs
                i = j
            }
            i++
        }
        return result
    }

    internal fun parseHlsText(text: String, baseUrl: String): HlsMediaPlaylist {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val segments = mutableListOf<HlsSegment>()
        val keys = mutableMapOf<Int, HlsKey>()
        var currentKey: HlsKey? = null
        var init: HlsSegment? = null
        var pendingRange: String? = null
        var duration = 0.0
        var mediaSequence = 0L
        var endList = false
        var fmp4 = false
        var lastRangeEnd = 0L

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"] ?: "NONE"
                    currentKey = if (method.equals("NONE", true)) {
                        null
                    } else {
                        HlsKey(
                            method = method,
                            uri = attrs["URI"]?.let { resolve(baseUrl, it) },
                            iv = attrs["IV"]
                        )
                    }
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    attrs["URI"]?.let {
                        init = HlsSegment(resolve(baseUrl, it), attrs["BYTERANGE"], mediaSequence)
                    }
                    fmp4 = true
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val raw = line.substringAfter(':').trim()
                    val length = raw.substringBefore('@').trim().toLongOrNull()
                    val offset = raw.substringAfter('@', "").trim().toLongOrNull()
                    if (length != null) {
                        val start = offset ?: lastRangeEnd
                        pendingRange = "$length@$start"
                        lastRangeEnd = start + length
                    } else {
                        pendingRange = raw
                    }
                }
                line.startsWith("#EXTINF:") -> {
                    duration += line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                }
                line.startsWith("#EXT-X-ENDLIST") -> endList = true
                !line.startsWith("#") -> {
                    val segmentUrl = resolve(baseUrl, line)
                    val index = segments.size
                    currentKey?.let { keys[index] = it }
                    segments += HlsSegment(segmentUrl, pendingRange, mediaSequence + index)
                    if (pendingRange == null) lastRangeEnd = 0L
                    pendingRange = null
                    if (segmentUrl.contains(".m4s", true) || segmentUrl.contains(".mp4", true)) fmp4 = true
                }
            }
        }
        return HlsMediaPlaylist(
            segments = segments,
            initSegment = init,
            keys = keys,
            durationSeconds = duration.toLong(),
            fmp4 = fmp4,
            endList = endList
        )
    }

    internal fun parseDashText(text: String, baseUrl: String): List<DashRepresentation> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
        val mpd = doc.documentElement
        val presentationDuration = parseIsoDuration(attr(mpd, "mediaPresentationDuration"))
        val period = firstChild(mpd, "Period") ?: return emptyList()
        val periodDuration = parseIsoDuration(attr(period, "duration")) ?: presentationDuration
        val periodBase = baseUrlOf(period, baseUrl)
        val result = mutableListOf<DashRepresentation>()

        for (adaptation in children(period, "AdaptationSet")) {
            val adaptationBase = baseUrlOf(adaptation, periodBase)
            val adaptationMime = attr(adaptation, "mimeType")
            val contentType = attr(adaptation, "contentType")
            val adaptationTemplate = firstChild(adaptation, "SegmentTemplate")
            val adaptationList = firstChild(adaptation, "SegmentList")
            val adaptationBaseSeg = firstChild(adaptation, "SegmentBase")
            val adaptationDrm = firstChild(adaptation, "ContentProtection") != null

            for (rep in children(adaptation, "Representation")) {
                val id = attr(rep, "id") ?: continue
                val repBase = baseUrlOf(rep, adaptationBase)
                val mime = attr(rep, "mimeType") ?: adaptationMime
                val audioOnly = mime?.startsWith("audio/", true) == true ||
                    contentType.equals("audio", true)
                val bandwidth = attr(rep, "bandwidth")?.toLongOrNull()
                val width = attr(rep, "width")?.toIntOrNull()
                val height = attr(rep, "height")?.toIntOrNull()
                val drm = adaptationDrm || firstChild(rep, "ContentProtection") != null

                val template = firstChild(rep, "SegmentTemplate") ?: adaptationTemplate
                    ?: firstChild(period, "SegmentTemplate") ?: firstChild(mpd, "SegmentTemplate")
                val list = firstChild(rep, "SegmentList") ?: adaptationList
                    ?: firstChild(period, "SegmentList") ?: firstChild(mpd, "SegmentList")
                val baseSeg = firstChild(rep, "SegmentBase") ?: adaptationBaseSeg
                    ?: firstChild(period, "SegmentBase") ?: firstChild(mpd, "SegmentBase")

                var initUrl: String? = null
                var segments: List<DashSegment> = emptyList()

                if (template != null) {
                    val media = attr(template, "media")
                    val initialization = attr(template, "initialization")
                    val startNumber = attr(template, "startNumber")?.toIntOrNull() ?: 1
                    val timescale = attr(template, "timescale")?.toLongOrNull() ?: 1L
                    val durationTicks = attr(template, "duration")?.toLongOrNull() ?: 0L
                    val times = mutableListOf<Long>()
                    val timeline = firstChild(template, "SegmentTimeline")
                    if (timeline != null) {
                        var previousEnd = 0L
                        for (s in children(timeline, "S")) {
                            val t = attr(s, "t")?.toLongOrNull() ?: previousEnd
                            val d = attr(s, "d")?.toLongOrNull() ?: 0L
                            val r = attr(s, "r")?.toIntOrNull() ?: 0
                            val repeats = if (r < 0) {
                                if (durationTicks > 0 && periodDuration != null) {
                                    ((periodDuration * timescale / durationTicks) - times.size).toInt().coerceAtLeast(1)
                                } else {
                                    1
                                }
                            } else {
                                r + 1
                            }
                            repeat(repeats.coerceAtMost(10_000)) {
                                times += t + it * d
                            }
                            previousEnd = t + repeats * d
                        }
                    } else if (durationTicks > 0 && periodDuration != null) {
                        val count = ceil(periodDuration.toDouble() * timescale / durationTicks).toInt()
                            .coerceIn(1, 20_000)
                        repeat(count) { times += it * durationTicks }
                    }
                    if (media != null && times.isNotEmpty()) {
                        segments = times.mapIndexed { index, time ->
                            val number = startNumber + index
                            DashSegment(resolve(repBase, expandTemplate(media, id, bandwidth, number, time)))
                        }
                    }
                    if (initialization != null) {
                        initUrl = resolve(repBase, expandTemplate(initialization, id, bandwidth, startNumber, 0))
                    }
                } else if (list != null) {
                    initUrl = firstChild(list, "Initialization")?.let { attr(it, "sourceURL") }
                        ?.let { resolve(repBase, it) }
                    segments = children(list, "SegmentURL").mapNotNull { seg ->
                        attr(seg, "media")?.let { DashSegment(resolve(repBase, it), attr(seg, "mediaRange")) }
                    }
                } else if (baseSeg != null) {
                    initUrl = firstChild(baseSeg, "Initialization")?.let { attr(it, "sourceURL") }
                        ?.let { resolve(repBase, it) }
                    segments = listOf(DashSegment(repBase))
                } else {
                    segments = listOf(DashSegment(repBase))
                }

                if (segments.isNotEmpty()) {
                    result += DashRepresentation(
                        id = id,
                        mimeType = mime,
                        bandwidth = bandwidth,
                        width = width,
                        height = height,
                        audioOnly = audioOnly,
                        durationSeconds = periodDuration,
                        initUrl = initUrl,
                        segments = segments,
                        drm = drm
                    )
                }
            }
        }
        return result
    }

    private fun fetchText(client: OkHttpClient, spec: DownloadSpec): String {
        val builder = Request.Builder().url(spec.url).get()
            .header("User-Agent", spec.userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT)
            .header("Accept", "*/*")
        spec.referer?.takeIf { it.isNotBlank() }?.let { builder.header("Referer", it) }
        spec.cookies?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }
        spec.extraHeaders.forEach { (key, value) -> builder.header(key, value) }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty response")
            val bytes = body.bytes()
            if (bytes.size > MAX_MANIFEST_BYTES) throw IOException("Manifest too large")
            return bytes.toString(Charsets.UTF_8)
        }
    }

    private fun parseAttributes(value: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        Regex("([A-Za-z0-9-]+)=(\"[^\"]*\"|[^,]*)").findAll(value).forEach { match ->
            result[match.groupValues[1]] = match.groupValues[2].trim().trim('"')
        }
        return result
    }

    private fun resolve(base: String, reference: String): String {
        if (reference.startsWith("http://", true) || reference.startsWith("https://", true)) return reference
        return base.toHttpUrlOrNull()?.resolve(reference)?.toString() ?: reference
    }

    private fun expandTemplate(
        template: String,
        representationId: String,
        bandwidth: Long?,
        number: Int,
        time: Long
    ): String {
        val values = mapOf(
            "RepresentationID" to representationId,
            "Bandwidth" to (bandwidth?.toString() ?: ""),
            "Number" to number.toString(),
            "Time" to time.toString()
        )
        val dollar = "$"
        val token = Regex("\\" + dollar + "([A-Za-z]+)(?:%0(\\d+)d)?\\" + dollar)
        return token.replace(template) { match ->
            val value = values[match.groupValues[1]] ?: return@replace match.value
            val width = match.groupValues[2].toIntOrNull()
            if (width != null && width > 0) value.padStart(width, '0') else value
        }
    }

    private fun parseIsoDuration(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val match = Regex("P(?:([0-9.]+)D)?(?:T(?:([0-9.]+)H)?(?:([0-9.]+)M)?(?:([0-9.]+)S)?)?")
            .matchEntire(value) ?: return null
        val days = match.groupValues[1].toDoubleOrNull() ?: 0.0
        val hours = match.groupValues[2].toDoubleOrNull() ?: 0.0
        val minutes = match.groupValues[3].toDoubleOrNull() ?: 0.0
        val seconds = match.groupValues[4].toDoubleOrNull() ?: 0.0
        return (days * 86_400 + hours * 3_600 + minutes * 60 + seconds).toLong()
    }

    private fun attr(element: Element, name: String): String? =
        element.getAttribute(name).takeIf { it.isNotBlank() }

    private fun baseUrlOf(element: Element, parent: String): String {
        val child = firstChild(element, "BaseURL") ?: return parent
        return resolve(parent, child.textContent.trim())
    }

    private fun firstChild(element: Element, name: String): Element? {
        val nodes = element.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && (node.tagName == name || node.localName == name)) return node
        }
        return null
    }

    private fun children(element: Element, name: String): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = element.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && (node.tagName == name || node.localName == name)) result += node
        }
        return result
    }

    private const val MAX_MANIFEST_BYTES = 4 * 1024 * 1024
}
