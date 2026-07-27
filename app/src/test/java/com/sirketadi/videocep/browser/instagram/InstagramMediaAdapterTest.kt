package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramMediaAdapterTest {
    @Test
    fun `adapter preserves refresh recipe and direct audio pairing`() {
        val result = InstagramMediaResult(
            canonicalUrl = "https://www.instagram.com/reel/ABC/",
            mediaId = "123",
            title = "Başlık",
            resolverMode = InstagramResolverMode.PUBLIC,
            items = listOf(
                InstagramMediaItem(
                    mediaIndex = 0,
                    mediaId = "123",
                    title = "Başlık",
                    thumbnailUrl = null,
                    durationMs = 1_000,
                    variants = listOf(
                        InstagramMediaVariant(
                            url = "https://video.cdninstagram.com/v.mp4",
                            kind = MediaKind.DIRECT,
                            headers = mapOf("Referer" to "https://www.instagram.com/"),
                            audioUrl = "https://audio.cdninstagram.com/a.m4a",
                            audioHeaders = mapOf("Referer" to "https://www.instagram.com/"),
                            height = 1080,
                            label = "1080p",
                            mediaIndex = 0,
                            qualityKey = "1080|video|audio",
                        ),
                    ),
                ),
            ),
        )

        val variant = InstagramMediaAdapter().adapt(result).variants.single()
        assertEquals("https://audio.cdninstagram.com/a.m4a", variant.audioUrl)
        assertTrue(variant.capability?.requiresMerge == true)
        assertNotNull(variant.instagramRecipe)
        assertEquals(0, variant.instagramRecipe?.mediaIndex)
    }

    @Test
    fun `adapter parses inline dash and keeps context recipe`() {
        val manifest = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011">
              <Period>
                <AdaptationSet mimeType="video/mp4"><Representation id="v" height="720" bandwidth="1000000" /></AdaptationSet>
                <AdaptationSet mimeType="audio/mp4"><Representation id="a" bandwidth="128000" /></AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val result = InstagramMediaResult(
            canonicalUrl = "https://www.instagram.com/p/ABC/",
            mediaId = "m1",
            title = null,
            resolverMode = InstagramResolverMode.AUTHENTICATED,
            items = listOf(
                InstagramMediaItem(
                    0, "m1", null, null, null,
                    listOf(
                        InstagramMediaVariant(
                            url = null,
                            inlineDashManifest = manifest,
                            kind = MediaKind.DASH,
                            headers = emptyMap(),
                            label = "DASH",
                            mediaIndex = 0,
                            qualityKey = "dash:test",
                        ),
                    ),
                ),
            ),
        )

        val adapted = InstagramMediaAdapter().adapt(result)
        assertTrue(adapted.variants.isNotEmpty())
        assertTrue(adapted.variants.all { it.instagramRecipe?.canonicalPostUrl == result.canonicalUrl })
    }
    @Test
    fun `adapter rejects inline dash pointing outside Instagram CDN`() {
        val manifest = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <Representation id="v" height="720" bandwidth="1000000">
                    <BaseURL>https://evil.example/video.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val result = InstagramMediaResult(
            canonicalUrl = "https://www.instagram.com/p/ABC/",
            mediaId = "m1",
            title = null,
            resolverMode = InstagramResolverMode.PUBLIC,
            items = listOf(
                InstagramMediaItem(
                    0, "m1", null, null, null,
                    listOf(
                        InstagramMediaVariant(
                            url = null,
                            inlineDashManifest = manifest,
                            kind = MediaKind.DASH,
                            headers = mapOf("Cookie" to "must-not-leak"),
                            label = "DASH",
                            mediaIndex = 0,
                            qualityKey = "dash:unsafe",
                        ),
                    ),
                ),
            ),
        )

        assertTrue(InstagramMediaAdapter().adapt(result).variants.isEmpty())
    }

}
