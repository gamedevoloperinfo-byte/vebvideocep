package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MediaRequestHeadersTest {
    @Test
    fun `uses cookies for media host and adds cross origin context`() {
        val requestedUrls = mutableListOf<String>()

        val headers = MediaRequestHeaders.build(
            captured = emptyMap(),
            mediaUrl = "https://cdn.example/video/master.m3u8",
            pageUrl = "https://player.example/embed/42#play",
            userAgent = "Browser UA",
            cookieProvider = { url ->
                requestedUrls += url
                "cdn_session=valid"
            },
        )

        assertEquals(listOf("https://cdn.example/video/master.m3u8"), requestedUrls)
        assertEquals("cdn_session=valid", headers["Cookie"])
        assertEquals("Browser UA", headers["User-Agent"])
        assertEquals("https://player.example/", headers["Referer"])
        assertEquals("https://player.example", headers["Origin"])
    }

    @Test
    fun `preserves captured origin without case duplicate`() {
        val headers = MediaRequestHeaders.build(
            captured = mapOf("origin" to "https://captured.example"),
            mediaUrl = "https://cdn.example/video.mp4",
            pageUrl = "https://page.example/watch",
            userAgent = "",
            cookieProvider = { null },
        )

        assertEquals("https://captured.example", headers["origin"])
        assertFalse(headers.containsKey("Origin"))
    }

    @Test
    fun `does not invent origin for same origin media`() {
        val headers = MediaRequestHeaders.build(
            captured = emptyMap(),
            mediaUrl = "https://page.example/video.mp4",
            pageUrl = "https://page.example/watch",
            userAgent = "",
            cookieProvider = { null },
        )

        assertNull(headers["Origin"])
        assertEquals("https://page.example/watch", headers["Referer"])
    }

    @Test
    fun `refreshes cookie without duplicating header casing`() {
        val headers = MediaRequestHeaders.refreshTargetCookie(
            headers = mapOf("cookie" to "old=1", "Accept" to "video/*"),
            mediaUrl = "https://cdn.example/video.mp4",
            sourcePageUrl = null,
            cookieProvider = { "new=2" },
        )

        assertFalse(headers.containsKey("cookie"))
        assertEquals("new=2", headers["Cookie"])
        assertEquals("video/*", headers["Accept"])
    }

    @Test
    fun `keeps captured cookie when cross origin target has no browser cookie`() {
        val requestedUrls = mutableListOf<String>()
        val headers = MediaRequestHeaders.refreshTargetCookie(
            headers = mapOf(
                "Cookie" to "captured_session=valid",
                "Referer" to "https://page.example/watch",
            ),
            mediaUrl = "https://cdn.example/video.mp4",
            sourcePageUrl = "https://page.example/watch",
            cookieProvider = { url ->
                requestedUrls += url
                null
            },
        )

        assertEquals("captured_session=valid", headers["Cookie"])
        assertEquals(listOf("https://cdn.example/video.mp4"), requestedUrls)
    }

    @Test
    fun `does not send page cookie to a different media origin`() {
        val requestedUrls = mutableListOf<String>()
        val headers = MediaRequestHeaders.build(
            captured = emptyMap(),
            mediaUrl = "https://cdn.example/video.mp4",
            pageUrl = "https://page.example/watch",
            userAgent = "Browser UA",
            cookieProvider = { url ->
                requestedUrls += url
                if (url.contains("page.example")) "page_session=private" else null
            },
        )

        assertNull(headers["Cookie"])
        assertEquals(listOf("https://cdn.example/video.mp4"), requestedUrls)
    }

    @Test
    fun `removes headers that cannot be reused across manifest segments`() {
        val headers = MediaRequestHeaders.forDownload(
            mapOf(
                "Range" to "bytes=100-200",
                "if-range" to "etag",
                "Host" to "old.example",
                "Content-Length" to "100",
                "Accept-Encoding" to "gzip",
                "Authorization" to "Bearer token",
                "Referer" to "https://page.example/watch",
            ),
        )

        assertFalse(headers.keys.any { it.equals("Range", ignoreCase = true) })
        assertFalse(headers.keys.any { it.equals("If-Range", ignoreCase = true) })
        assertFalse(headers.keys.any { it.equals("Host", ignoreCase = true) })
        assertEquals("Bearer token", headers["Authorization"])
        assertEquals("https://page.example/watch", headers["Referer"])
    }
    @Test
    fun `does not treat unrelated public suffix hosts as same site`() {
        val requestedUrls = mutableListOf<String>()
        val headers = MediaRequestHeaders.build(
            captured = emptyMap(),
            mediaUrl = "https://media.other.co.uk/video.mp4",
            pageUrl = "https://account.example.co.uk/watch?token=secret",
            userAgent = "Browser UA",
            cookieProvider = { url ->
                requestedUrls += url
                if (url.contains("account.example.co.uk")) "private=1" else null
            },
        )

        assertNull(headers["Cookie"])
        assertEquals("https://account.example.co.uk/", headers["Referer"])
        assertEquals(listOf("https://media.other.co.uk/video.mp4"), requestedUrls)
    }

    @Test
    fun `uses parent cookie only for an actual subdomain relationship`() {
        val requestedUrls = mutableListOf<String>()
        val headers = MediaRequestHeaders.build(
            captured = emptyMap(),
            mediaUrl = "https://cdn.media.example.com/video.mp4",
            pageUrl = "https://media.example.com/watch",
            userAgent = "Browser UA",
            cookieProvider = { url ->
                requestedUrls += url
                if (url == "https://media.example.com/watch") "session=ok" else null
            },
        )

        assertEquals("session=ok", headers["Cookie"])
        assertEquals(
            listOf(
                "https://cdn.media.example.com/video.mp4",
                "https://media.example.com/watch",
            ),
            requestedUrls,
        )
    }

}
