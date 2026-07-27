package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class ServiceWorkerRequestRouterTest {
    @Test
    fun `referer routes a cross origin media request to its page session`() {
        val result = ServiceWorkerRequestRouter.selectSessionId(
            requestUrl = "https://cdn.example.net/video/master.m3u8",
            referer = "https://video.example.com/watch/42",
            pageUrls = mapOf(
                "video" to "https://video.example.com/watch/42",
                "social" to "https://social.example.org/",
            ),
            activeSessions = emptySet(),
        )

        assertEquals("video", result)
    }

    @Test
    fun `request host is used when referer is absent`() {
        val result = ServiceWorkerRequestRouter.selectSessionId(
            requestUrl = "https://video.example.com/media/movie.mp4",
            referer = null,
            pageUrls = mapOf(
                "video" to "https://video.example.com/watch",
                "social" to "https://social.example.org/",
            ),
            activeSessions = emptySet(),
        )

        assertEquals("video", result)
    }

    @Test
    fun `ambiguous cross origin request is not broadcast across tabs`() {
        val result = ServiceWorkerRequestRouter.selectSessionId(
            requestUrl = "https://cdn.example.net/video/master.m3u8",
            referer = null,
            pageUrls = mapOf(
                "video" to "https://video.example.com/watch",
                "social" to "https://social.example.org/",
            ),
            activeSessions = emptySet(),
        )

        assertEquals(null, result)
    }

    @Test
    fun `single open session is a safe fallback when headers omit referer`() {
        val result = ServiceWorkerRequestRouter.selectSessionId(
            requestUrl = "https://cdn.example.net/video/master.m3u8",
            referer = null,
            pageUrls = mapOf("video" to "https://video.example.com/watch"),
            activeSessions = emptySet(),
        )

        assertEquals("video", result)
    }

    @Test
    fun `exact referer path wins over active same-host tab`() {
        val result = ServiceWorkerRequestRouter.selectSessionId(
            requestUrl = "https://cdn.example.net/video/master.m3u8",
            referer = "https://video.example.com/watch/42",
            pageUrls = mapOf(
                "video1" to "https://video.example.com/watch/42",
                "video2" to "https://video.example.com/watch/99",
            ),
            activeSessions = setOf("video2")
        )

        assertEquals("video1", result)
    }

    @Test
    fun `same host tabs remain ambiguous without exact referer`() {
        val result = ServiceWorkerRequestRouter.selectSessionId(
            requestUrl = "https://video.xx.fbcdn.net/a.mp4",
            referer = "https://www.facebook.com/",
            pageUrls = mapOf(
                "facebookA" to "https://www.facebook.com/reel/101",
                "facebookB" to "https://www.facebook.com/reel/202",
            ),
            activeSessions = emptySet(),
        )

        assertEquals(null, result)
    }
}
