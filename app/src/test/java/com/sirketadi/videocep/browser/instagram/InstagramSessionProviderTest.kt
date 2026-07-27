package com.sirketadi.videocep.browser.instagram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramSessionProviderTest {
    @Test
    fun `page cookie is never copied into generic inline dash segment headers`() {
        val context = InstagramRequestContext(
            userAgent = "ua",
            cookies = "sessionid=private; csrftoken=secret",
            csrfToken = "secret",
            appId = "app",
            asbdId = "asbd",
            referer = "https://www.instagram.com/reel/ABC/",
            authenticated = true,
            capturedAt = 1L,
        )

        val manifestHeaders = context.headersForManifestSegments()
        assertFalse(manifestHeaders.keys.any { it.equals("Cookie", ignoreCase = true) })
        assertEquals("https://www.instagram.com/reel/ABC/", manifestHeaders["Referer"])
    }

    @Test
    fun `cookies are bound to exact page or media target`() {
        val context = InstagramRequestContext(
            userAgent = "ua",
            cookies = "sessionid=private",
            csrfToken = "csrf",
            appId = "app",
            asbdId = null,
            referer = "https://www.instagram.com/reel/ABC/",
            authenticated = true,
            capturedAt = 1L,
        )

        assertTrue(
            context.headersForPage("https://www.instagram.com/api/graphql")
                .containsKey("Cookie"),
        )
        assertEquals(
            "cdn-cookie=one",
            context.headersForMedia(
                "https://scontent.cdninstagram.com/video.mp4",
                "cdn-cookie=one",
            )["Cookie"],
        )
        assertTrue(context.headersForMedia("https://evil.example/video.mp4", "leak=1").isEmpty())
    }
}
