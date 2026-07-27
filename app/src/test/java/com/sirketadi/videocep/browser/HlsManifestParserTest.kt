package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class HlsManifestParserTest {
    @Test
    fun parsesMasterPlaylistMetadata() {
        val manifest = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",URI="audio/main.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="Türkçe",LANGUAGE="tr",URI="subs/tr.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1800000,RESOLUTION=1280x720,AUDIO="audio",SUBTITLES="subs"
            media/720.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4200000,RESOLUTION=1920x1080
            https://cdn.example/video/1080.m3u8
        """.trimIndent()
        val result = HlsManifestParser.parse(
            "https://example.com/master.m3u8",
            manifest,
            mapOf("Referer" to "https://example.com/watch"),
        )
        assertFalse(result.protectedContent)
        assertEquals(2, result.variants.size)
        val selectedManifest = decodeDataManifest(result.variants.first().url)
        assertTrue(selectedManifest.contains("URI=\"https://example.com/audio/main.m3u8\""))
        assertTrue(selectedManifest.contains("https://example.com/media/720.m3u8"))
        assertFalse(selectedManifest.contains("https://cdn.example/video/1080.m3u8"))
        assertFalse(selectedManifest.contains("TYPE=SUBTITLES"))
        assertFalse(selectedManifest.contains("SUBTITLES=\"subs\""))
        assertEquals("Türkçe", result.variants.first().subtitles.single().label)
        assertEquals("tr", result.variants.first().subtitles.single().language)
        assertEquals("https://example.com/subs/tr.m3u8", result.variants.first().subtitles.single().url)
        assertEquals(1080, result.variants.last().height)
    }

    @Test
    fun `selected variant keeps only its referenced audio group`() {
        val manifest = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="low-audio",URI=audio/low.m3u8
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="high-audio",URI="audio/high.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,AVERAGE-BANDWIDTH=1500000,RESOLUTION=1280x720,AUDIO="low-audio"
            video/720.m3u8
        """.trimIndent()

        val result = HlsManifestParser.parse(
            "https://example.com/path/master.m3u8",
            manifest,
            emptyMap(),
        )
        val selected = result.variants.single()
        val selectedManifest = decodeDataManifest(selected.url)

        assertEquals(1_500_000L, selected.bandwidth)
        assertTrue(selectedManifest.contains("https://example.com/path/audio/low.m3u8"))
        assertFalse(selectedManifest.contains("audio/high.m3u8"))
    }

    @Test
    fun `expands manifest variables before resolving urls`() {
        val manifest = """
            #EXTM3U
            #EXT-X-DEFINE:NAME="cdn",VALUE="https://media.example"
            #EXT-X-DEFINE:QUERYPARAM="token"
            #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720
            {${'$'}cdn}/video/720.m3u8?token={${'$'}token}
        """.trimIndent()

        val result = HlsManifestParser.parse(
            "https://example.com/master.m3u8?token=signed",
            manifest,
            emptyMap(),
        )
        val selectedManifest = decodeDataManifest(result.variants.single().url)

        assertTrue(selectedManifest.contains("https://media.example/video/720.m3u8?token=signed"))
    }

    @Test
    fun marksMediaPlaylistWithoutEndListAsLive() {
        val manifest = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6,
            segment.ts
        """.trimIndent()

        val result = HlsManifestParser.parse(
            "https://example.com/live.m3u8",
            manifest,
            emptyMap(),
        )

        assertTrue(result.liveContent)
    }

    @Test
    fun acceptsFinishedMediaPlaylist() {
        val manifest = """
            #EXTM3U
            #EXTINF:6,
            segment.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val result = HlsManifestParser.parse(
            "https://example.com/movie.m3u8",
            manifest,
            emptyMap(),
        )

        assertFalse(result.liveContent)
    }

    @Test
    fun rejectsSampleAesProtection() {
        val manifest = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://license"
            #EXTINF:4,
            segment.ts
        """.trimIndent()
        val result = HlsManifestParser.parse(
            "https://example.com/protected.m3u8",
            manifest,
            emptyMap(),
        )
        assertTrue(result.protectedContent)
        assertTrue(result.variants.isEmpty())
    }

    private fun decodeDataManifest(url: String): String {
        assertTrue(url.startsWith("data:application/x-mpegURL;base64,"))
        return String(Base64.getDecoder().decode(url.substringAfter(',')), Charsets.UTF_8)
    }
}
