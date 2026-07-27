package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class DashManifestParserTest {
    @Test
    fun extractsVideoRepresentations() {
        val manifest = """
            <?xml version="1.0" encoding="UTF-8"?>
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <Representation id="1" bandwidth="1800000" width="1280" height="720" />
                  <Representation id="2" bandwidth="4200000" width="1920" height="1080" />
                </AdaptationSet>
                <AdaptationSet mimeType="audio/mp4">
                  <Representation id="3" bandwidth="128000" />
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val result = DashManifestParser.parse(
            "https://example.com/manifest.mpd",
            manifest,
            emptyMap(),
        )
        assertFalse(result.protectedContent)
        assertEquals(listOf(720, 1080), result.variants.mapNotNull { it.height })
    }

    @Test
    fun `infers audio and video representations without mime type`() {
        val manifest = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011">
              <Period>
                <AdaptationSet codecs="avc1.640028">
                  <Representation id="video" bandwidth="3000000" width="1920" height="1080" />
                </AdaptationSet>
                <AdaptationSet codecs="mp4a.40.2">
                  <Representation id="audio" bandwidth="128000" audioSamplingRate="48000" />
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val result = DashManifestParser.parse(
            "https://example.com/manifest.mpd",
            manifest,
            emptyMap(),
        )

        assertEquals(listOf(1080), result.variants.mapNotNull { it.height })
    }

    @Test
    fun `resolves nested base urls before segment templates`() {
        val manifest = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011">
              <BaseURL>https://cdn.example/root/</BaseURL>
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <BaseURL>video/</BaseURL>
                  <SegmentTemplate media="chunks/${'$'}Number${'$'}.m4s" initialization="init.mp4" />
                  <Representation id="video" bandwidth="3000000" width="1920" height="1080" />
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val result = DashManifestParser.parse(
            "https://origin.example/manifests/main.mpd",
            manifest,
            emptyMap(),
        )
        val selected = String(
            Base64.getDecoder().decode(result.variants.single().url.substringAfter("base64,")),
            Charsets.UTF_8,
        )

        assertTrue(selected.contains("https://cdn.example/root/video/chunks/${'$'}Number${'$'}.m4s"))
        assertTrue(selected.contains("https://cdn.example/root/video/init.mp4"))
    }

    @Test
    fun selectedQualityContainsOnlyRequestedVideoAndKeepsAudio() {
        val manifest = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <SegmentTemplate media="video/chunk.m4s" />
                  <Representation id="low" bandwidth="1000000" height="720" />
                  <Representation id="high" bandwidth="4000000" height="1080" />
                </AdaptationSet>
                <AdaptationSet mimeType="audio/mp4">
                  <Representation id="audio" bandwidth="128000" />
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val result = DashManifestParser.parse(
            "https://example.com/path/manifest.mpd",
            manifest,
            emptyMap(),
        )
        val selected = result.variants.single { it.height == 720 }
        val filtered = String(
            Base64.getDecoder().decode(selected.url.substringAfter("base64,")),
            Charsets.UTF_8,
        )

        assertTrue(filtered.contains("id=\"low\""))
        assertFalse(filtered.contains("id=\"high\""))
        assertTrue(filtered.contains("id=\"audio\""))
        assertTrue(filtered.contains("https://example.com/path/video/chunk.m4s"))
    }

    @Test
    fun marksDynamicManifestAsLive() {
        val manifest = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="dynamic">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <Representation id="live" bandwidth="1000000" height="720" />
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val result = DashManifestParser.parse(
            "https://example.com/live.mpd",
            manifest,
            emptyMap(),
        )

        assertTrue(result.dynamicContent)
    }

    @Test
    fun rejectsContentProtection() {
        val manifest = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011">
              <Period><AdaptationSet><ContentProtection schemeIdUri="urn:uuid:test" /></AdaptationSet></Period>
            </MPD>
        """.trimIndent()
        val result = DashManifestParser.parse(
            "https://example.com/manifest.mpd",
            manifest,
            emptyMap(),
        )
        assertTrue(result.protectedContent)
    }
}
