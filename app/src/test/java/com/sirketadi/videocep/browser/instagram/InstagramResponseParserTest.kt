package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramResponseParserTest {
    private val parser = InstagramResponseParser()
    private val mediaHeaders: (String) -> Map<String, String> = {
        mapOf("Referer" to "https://www.instagram.com/")
    }

    @Test
    fun `parses structured single video with multiple qualities and audio`() {
        val body = """
            {
              "items": [{
                "id": "9988",
                "caption": {"text": "Örnek video"},
                "audio_url": "https://audio.cdninstagram.com/a.m4a?token=secret",
                "video_versions": [
                  {"url":"https://video.cdninstagram.com/v720.mp4?token=one","width":1280,"height":720,"bitrate":1800000},
                  {"url":"https://video.cdninstagram.com/v1080.mp4?token=two","width":1920,"height":1080,"bitrate":4200000}
                ]
              }]
            }
        """.trimIndent()

        val outcome = parser.parse(
            body = body,
            sourceUrl = "https://www.instagram.com/p/ABC/",
            canonicalUrl = "https://www.instagram.com/p/ABC/",
            resolverMode = InstagramResolverMode.PUBLIC,
            mediaHeaders = mediaHeaders,
            dashHeaders = emptyMap(),
        ) as InstagramParseOutcome.Media

        val item = outcome.result.items.single()
        assertEquals("9988", item.mediaId)
        assertEquals(listOf(720, 1080), item.variants.mapNotNull { it.height })
        assertTrue(item.variants.all { it.audioUrl?.contains("audio.cdninstagram.com") == true })
    }

    @Test
    fun `parses carousel videos as separate media items`() {
        val body = """
            {"carousel_media":[
              {"id":"1","video_url":"https://s1.cdninstagram.com/one.mp4"},
              {"id":"2","video_url":"https://s2.cdninstagram.com/two.mp4"}
            ]}
        """.trimIndent()

        val outcome = parser.parse(
            body,
            "https://www.instagram.com/p/CAROUSEL/",
            "https://www.instagram.com/p/CAROUSEL/",
            InstagramResolverMode.PUBLIC,
            mediaHeaders,
            emptyMap(),
        ) as InstagramParseOutcome.Media

        assertEquals(2, outcome.result.items.size)
        assertEquals(listOf(0, 1), outcome.result.items.map { it.mediaIndex })
    }

    @Test
    fun `parses inline dash without converting it to blob url`() {
        val body = """
            {"id":"42","dash_manifest":"<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\"><Period><AdaptationSet mimeType=\"video/mp4\"><Representation id=\"v\" height=\"720\" bandwidth=\"1000000\" /></AdaptationSet><AdaptationSet mimeType=\"audio/mp4\"><Representation id=\"a\" bandwidth=\"128000\" /></AdaptationSet></Period></MPD>"}
        """.trimIndent()

        val outcome = parser.parse(
            body,
            "https://www.instagram.com/reel/ABC/",
            "https://www.instagram.com/reel/ABC/",
            InstagramResolverMode.AUTHENTICATED,
            mediaHeaders,
            mapOf("Referer" to "https://www.instagram.com/"),
        ) as InstagramParseOutcome.Media

        val dash = outcome.result.items.single().variants.single()
        assertEquals(MediaKind.DASH, dash.kind)
        assertTrue(dash.url == null)
        assertTrue(dash.inlineDashManifest?.contains("<MPD") == true)
    }

    @Test
    fun `classifies login challenge rate private region and removed responses`() {
        fun parse(body: String, source: String = "https://www.instagram.com/p/A/") = parser.parse(
            body, source, source, InstagramResolverMode.PUBLIC, mediaHeaders, emptyMap(),
        )

        assertEquals(InstagramParseOutcome.LoginRequired, parse("login_required accounts/login log in"))
        assertEquals(InstagramParseOutcome.ChallengeRequired, parse("challenge_required"))
        assertEquals(InstagramParseOutcome.RateLimited, parse("Please wait a few minutes"))
        assertEquals(InstagramParseOutcome.PrivateOrUnauthorized, parse("This account is private"))
        assertEquals(InstagramParseOutcome.RegionRestricted, parse("Not available in your country"))
        assertEquals(InstagramParseOutcome.ContentNotFound, parse("Page isn't available"))
    }
    @Test
    fun `does not treat CDN image content url as video`() {
        val body = """
            {"@type":"ImageObject","contentUrl":"https://scontent.cdninstagram.com/photo.jpg"}
        """.trimIndent()

        val outcome = parser.parse(
            body,
            "https://www.instagram.com/p/IMAGE/",
            "https://www.instagram.com/p/IMAGE/",
            InstagramResolverMode.PUBLIC,
            mediaHeaders,
            emptyMap(),
        )

        assertEquals(InstagramParseOutcome.NoMediaFound, outcome)
    }

    @Test
    fun `pairs direct video url with sibling audio url`() {
        val body = """
            {
              "id":"pair-1",
              "video_url":"https://video.cdninstagram.com/direct.mp4",
              "audio_url":"https://audio.cdninstagram.com/direct.m4a"
            }
        """.trimIndent()

        val outcome = parser.parse(
            body,
            "https://www.instagram.com/reel/PAIR/",
            "https://www.instagram.com/reel/PAIR/",
            InstagramResolverMode.PUBLIC,
            mediaHeaders,
            emptyMap(),
        ) as InstagramParseOutcome.Media

        assertEquals(
            "https://audio.cdninstagram.com/direct.m4a",
            outcome.result.items.single().variants.single().audioUrl,
        )
    }

}
