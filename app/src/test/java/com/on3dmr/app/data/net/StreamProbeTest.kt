package com.on3dmr.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamProbeTest {

    @Test
    fun hlsMediaPlaylistParsesSegmentsMapAndAesKey() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-TARGETDURATION:4
            #EXT-X-MEDIA-SEQUENCE:10
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x0123456789abcdef0123456789abcdef
            #EXTINF:4.0,
            seg0.m4s
            #EXTINF:4.0,
            seg1.m4s
            #EXT-X-ENDLIST
        """.trimIndent()

        val playlist = StreamProbe.parseHlsText(text, "https://cdn.example.com/path/index.m3u8")

        assertEquals(2, playlist.segments.size)
        assertEquals("https://cdn.example.com/path/seg0.m4s", playlist.segments[0].url)
        assertEquals(8L, playlist.durationSeconds)
        assertTrue(playlist.fmp4)
        assertNotNull(playlist.initSegment)
        assertEquals("AES-128", playlist.keys[0]?.method)
        assertEquals("https://cdn.example.com/path/key.bin", playlist.keys[0]?.uri)
    }

    @Test
    fun hlsMasterParsesVariantsAndResolvesRelativeUris() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
            high/index.m3u8
        """.trimIndent()

        val variants = StreamProbe.parseMaster(text, "https://cdn.example.com/master.m3u8")

        assertEquals(2, variants.size)
        assertEquals("https://cdn.example.com/high/index.m3u8", variants[1].first)
        assertEquals("1280x720", variants[1].second["RESOLUTION"])
        assertEquals("2500000", variants[1].second["BANDWIDTH"])
    }

    @Test
    fun dashTemplateExpandsNumberPaddingAndInitialization() {
        val mpd = """<?xml version="1.0" encoding="utf-8"?>
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" mediaPresentationDuration="PT12S">
              <Period>
                <AdaptationSet mimeType="video/mp4" contentType="video">
                  <SegmentTemplate timescale="1" duration="4" startNumber="1"
                      initialization="init-${'$'}RepresentationID${'$'}.mp4"
                      media="seg-${'$'}Number%05d${'$'}.m4s"/>
                  <Representation id="v720" bandwidth="2000000" width="1280" height="720"/>
                </AdaptationSet>
              </Period>
            </MPD>""".trimIndent()

        val representations = StreamProbe.parseDashText(mpd, "https://cdn.example.com/manifest.mpd")

        assertEquals(1, representations.size)
        val video = representations[0]
        assertEquals(3, video.segments.size)
        assertEquals("https://cdn.example.com/seg-00001.m4s", video.segments[0].url)
        assertEquals("https://cdn.example.com/init-v720.mp4", video.initUrl)
        assertEquals(12L, video.durationSeconds)
        assertEquals(1280, video.width)
        assertEquals(720, video.height)
        assertEquals(2000000L, video.bandwidth)
    }

    @Test
    fun dashTimelineAndAudioRepresentationAreParsed() {
        val mpd = """<?xml version="1.0" encoding="utf-8"?>
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" mediaPresentationDuration="PT8S">
              <Period>
                <AdaptationSet mimeType="audio/mp4" contentType="audio">
                  <SegmentTemplate timescale="1000" startNumber="1"
                      initialization="audio-init.mp4" media="audio-${'$'}Time${'$'}.m4s">
                    <SegmentTimeline>
                      <S t="0" d="4000"/>
                      <S d="4000"/>
                    </SegmentTimeline>
                  </SegmentTemplate>
                  <Representation id="a1" bandwidth="128000"/>
                </AdaptationSet>
              </Period>
            </MPD>""".trimIndent()

        val representations = StreamProbe.parseDashText(mpd, "https://cdn.example.com/manifest.mpd")

        assertEquals(1, representations.size)
        val audio = representations[0]
        assertTrue(audio.audioOnly)
        assertEquals(2, audio.segments.size)
        assertEquals("https://cdn.example.com/audio-0.m4s", audio.segments[0].url)
        assertEquals("https://cdn.example.com/audio-4000.m4s", audio.segments[1].url)
    }

    @Test
    fun hlsByteRangeUsesPreviousEndWhenOffsetIsOmitted() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:4
            #EXT-X-TARGETDURATION:4
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:1000
            all.ts
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:500
            all.ts
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:200@3000
            all.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val playlist = StreamProbe.parseHlsText(text, "https://cdn.example.com/all.m3u8")

        assertEquals(listOf("1000@0", "500@1000", "200@3000"), playlist.segments.map { it.range })
    }


    @Test
    fun hlsMasterAudioRenditionIsResolved() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",URI="audio/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,AUDIO="aud"
            video/720.m3u8
        """.trimIndent()

        val audio = StreamProbe.parseAudioRenditions(text, "https://cdn.example.com/master.m3u8")

        assertEquals(1, audio.size)
        assertEquals("https://cdn.example.com/audio/en.m3u8", audio[0].first)
        assertEquals("English", audio[0].second["NAME"])
    }

    @Test
    fun streamTypeDetectsCommonManifestUrls() {
        assertEquals(StreamType.HLS, StreamType.detect("https://cdn.example.com/live/index.m3u8?token=1"))
        assertEquals(StreamType.DASH, StreamType.detect("https://cdn.example.com/movie/manifest.mpd"))
        assertEquals(StreamType.HLS, StreamType.detect("https://cdn.example.com/play?format=m3u8"))
        assertEquals(null, StreamType.detect("https://cdn.example.com/video.mp4"))
    }
}
