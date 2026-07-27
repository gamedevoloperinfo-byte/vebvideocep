package com.sirketadi.videocep.browser

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaCompatibilityInterceptorTest {
    private val server = MockWebServer()
    private val client = OkHttpClient.Builder()
        .addInterceptor(MediaCompatibilityInterceptor())
        .build()

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `retries forbidden media without origin first`() {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(200).setBody("segment"))
        val request = Request.Builder()
            .url(server.url("/segment.m4s"))
            .header("Referer", "https://page.example/watch")
            .header("Origin", "https://page.example")
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
        }

        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("https://page.example/watch", first.getHeader("Referer"))
        assertEquals("https://page.example/watch", second.getHeader("Referer"))
        assertNull(second.getHeader("Origin"))
    }

    @Test
    fun `removes referer only when origin retry is still forbidden`() {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(200).setBody("segment"))
        val request = Request.Builder()
            .url(server.url("/segment.m4s"))
            .header("Referer", "https://page.example/watch")
            .header("Origin", "https://page.example")
            .build()

        client.newCall(request).execute().close()

        server.takeRequest()
        val withoutOrigin = server.takeRequest()
        val withoutOriginAndReferer = server.takeRequest()
        assertEquals("https://page.example/watch", withoutOrigin.getHeader("Referer"))
        assertNull(withoutOrigin.getHeader("Origin"))
        assertNull(withoutOriginAndReferer.getHeader("Referer"))
        assertNull(withoutOriginAndReferer.getHeader("Origin"))
    }
}
