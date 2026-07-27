package com.sirketadi.videocep.browser

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkMediaResolverTest {
    private val server = MockWebServer()
    private val resolver = NetworkMediaResolver(OkHttpClient())

    @After
    fun tearDown() {
        CapturedMediaResponseCache.clear()
        server.shutdown()
    }

    @Test
    fun resolvesExtensionlessVideoFromResponseContentType() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "video/mp4")
                .setBody("x".repeat(60 * 1024)),
        )
        val url = server.url("/content?id=42").toString()

        val result = resolver.resolve(candidate(url, MediaKind.UNKNOWN))

        assertTrue(result is ResolveResult.Resolved)
        val variant = (result as ResolveResult.Resolved).variants.single()
        assertEquals(MediaKind.DIRECT, variant.kind)
        assertEquals("video/mp4", variant.mimeType)
    }

    @Test
    fun rejectsHtmlResponseDisguisedAsVideo() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<html>advertisement</html>"),
        )
        val url = server.url("/movie.mp4").toString()

        val result = resolver.resolve(candidate(url, MediaKind.DIRECT))

        assertTrue(result is ResolveResult.Unsupported)
    }

    @Test
    fun rejectsTinyDirectMediaPlaceholder() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "video/mp4")
                .setBody("placeholder"),
        )
        val url = server.url("/movie.mp4").toString()

        val result = resolver.resolve(candidate(url, MediaKind.DIRECT))

        assertTrue(result is ResolveResult.Unsupported)
    }

    @Test
    fun trustsDirectMediaAlreadyObservedByWebViewWithoutSecondRequest() = runBlocking {
        val url = server.url("/signed-once.mp4?token=short-lived").toString()
        val observed = candidate(url, MediaKind.DIRECT).copy(observedInWebView = true)

        val result = resolver.resolve(observed)

        assertTrue(result is ResolveResult.Resolved)
        assertEquals(MediaKind.DIRECT, (result as ResolveResult.Resolved).variants.single().kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun keepsObservedHlsAsOriginalWhenProbeIsForbidden() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))
        val url = server.url("/master.m3u8").toString()
        val observed = candidate(url, MediaKind.HLS).copy(observedInWebView = true)

        val result = resolver.resolve(observed)

        assertTrue(result is ResolveResult.Resolved)
        assertEquals(MediaKind.HLS, (result as ResolveResult.Resolved).variants.single().kind)
        assertEquals("Orijinal", result.variants.single().title)
    }

    @Test
    fun resolvesOneShotHlsFromCapturedResponseWithoutSecondRequest() = runBlocking {
        val url = server.url("/txt/master.txt?token=one-shot").toString()
        CapturedMediaResponseCache.put(
            requestUrl = url,
            resolvedUrl = url,
            contentType = "application/vnd.apple.mpegurl",
            body = (
                "#EXTM3U\n" +
                    "#EXT-X-STREAM-INF:BANDWIDTH=1280000,RESOLUTION=1280x720\n" +
                    "video/720/playlist.txt\n"
                ).toByteArray(),
        )

        val result = resolver.resolve(
            candidate(url, MediaKind.HLS).copy(observedInWebView = true),
        )

        assertTrue(result is ResolveResult.Resolved)
        assertEquals(720, (result as ResolveResult.Resolved).variants.single().height)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun returnsCachedResultBeforeTtlExpires() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/vnd.apple.mpegurl")
                .setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1280000\nchunklist.m3u8")
        )
        val url = server.url("/playlist.m3u8").toString()
        val candidate = candidate(url, MediaKind.UNKNOWN)
        
        // First request should hit the server
        val result1 = resolver.resolve(candidate)
        assertTrue(result1 is ResolveResult.Resolved)
        assertEquals(1, server.requestCount)

        // Second request should be served from cache
        val result2 = resolver.resolve(candidate)
        assertTrue(result2 === result1) // should be the exact same object reference
        assertEquals(1, server.requestCount) // Request count shouldn't increase
    }

    @Test
    fun `does not reuse cached result for a different signed query`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "video/mp4")
                .setBody("a".repeat(60 * 1024)),
        )
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "audio/mp4")
                .setBody("b".repeat(60 * 1024)),
        )
        val first = candidate(
            server.url("/content?token=first").toString(),
            MediaKind.UNKNOWN,
        )
        val second = candidate(
            server.url("/content?token=second").toString(),
            MediaKind.UNKNOWN,
        )

        val firstResult = resolver.resolve(first) as ResolveResult.Resolved
        val secondResult = resolver.resolve(second) as ResolveResult.Resolved

        assertEquals("video/mp4", firstResult.variants.single().mimeType)
        assertEquals("audio/mp4", secondResult.variants.single().mimeType)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun detectsDrmAndReturnsProtectedContent() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/vnd.apple.mpegurl")
                .setBody("#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"https://license.com\"")
        )
        val url = server.url("/drm.m3u8").toString()
        val candidate = candidate(url, MediaKind.UNKNOWN)

        val result = resolver.resolve(candidate)
        assertTrue(result is ResolveResult.ProtectedContent)
    }

    private fun candidate(url: String, kind: MediaKind) = MediaCandidate(
        url = url,
        pageUrl = "https://example.com/watch",
        kind = kind,
    )
}
