package com.sirketadi.videocep.browser

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalMediaResolverInlineDashTest {
    @Test
    fun `inline facebook dash is parsed natively and preserves context`() = runBlocking {
        val resolver = UniversalMediaResolver(NetworkMediaResolver(OkHttpClient()))
        val payload = FacebookInlineDashPayload(
            manifest = """
                <?xml version="1.0" encoding="UTF-8"?>
                <MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static">
                  <Period>
                    <AdaptationSet mimeType="video/mp4" contentType="video">
                      <Representation id="v1" width="1280" height="720" bandwidth="2000000">
                        <BaseURL>https://video.xx.fbcdn.net/video-720.mp4</BaseURL>
                      </Representation>
                    </AdaptationSet>
                    <AdaptationSet mimeType="audio/mp4" contentType="audio">
                      <Representation id="a1" bandwidth="128000">
                        <BaseURL>https://video.xx.fbcdn.net/audio.m4a</BaseURL>
                      </Representation>
                    </AdaptationSet>
                  </Period>
                </MPD>
            """.trimIndent(),
            mediaContextId = "ctx-A",
            platformMediaId = "101",
            postId = "101",
            permalink = "https://www.facebook.com/reel/101",
            requestGroupId = "req-A",
            pageUrl = "https://www.facebook.com/reel/101",
            reportedAt = 1L,
        )

        val result = resolver.resolve(
            candidates = emptyList(),
            inlineDashManifests = listOf(payload),
            capturedSubtitles = emptyList(),
            userAgent = "test-agent",
            currentMediaTitle = "Video A",
            cookieProvider = { null },
        )

        assertFalse(result.variants.isEmpty())
        assertTrue(result.variants.all { it.kind == MediaKind.DASH })
        assertTrue(result.variants.all { it.mediaContextId == "ctx-A" })
        assertTrue(result.variants.all { it.platformMediaId == "101" })
        assertTrue(result.variants.none { it.url.startsWith("blob:") })
        assertEquals(720, result.variants.first().height)
    }
}
