package com.sirketadi.videocep.browser

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewCookieJarTest {
    @Test
    fun `loads cookies only for requested media url`() {
        val store = FakeCookieStore(mapOf("https://cdn.example/video.m3u8" to "session=abc; quality=hd"))
        val jar = WebViewCookieJar(store)

        val cookies = jar.loadForRequest("https://cdn.example/video.m3u8".toHttpUrl())

        assertEquals(setOf("session", "quality"), cookies.map { it.name }.toSet())
        assertEquals(listOf("https://cdn.example/video.m3u8"), store.requestedUrls)
    }

    @Test
    fun `response cookie replaces stale WebView cookie immediately`() {
        val store = FakeCookieStore(mapOf("https://cdn.example/master.m3u8" to "session=old"))
        val jar = WebViewCookieJar(store)
        val url = "https://cdn.example/master.m3u8".toHttpUrl()
        val fresh = Cookie.Builder()
            .name("session")
            .value("fresh")
            .hostOnlyDomain("cdn.example")
            .path("/")
            .build()

        jar.saveFromResponse(url, listOf(fresh))

        val cookies = jar.loadForRequest("https://cdn.example/segment.ts".toHttpUrl())
        assertEquals("fresh", cookies.single { it.name == "session" }.value)
        assertTrue(store.savedCookies.any { it.second.startsWith("session=fresh") })
    }


    @Test
    fun `keeps same-name response cookies with different paths`() {
        val jar = WebViewCookieJar(FakeCookieStore())
        val responseUrl = "https://cdn.example/video/master.m3u8".toHttpUrl()
        val rootCookie = Cookie.Builder()
            .name("session")
            .value("root")
            .hostOnlyDomain("cdn.example")
            .path("/")
            .build()
        val videoCookie = Cookie.Builder()
            .name("session")
            .value("video")
            .hostOnlyDomain("cdn.example")
            .path("/video")
            .build()

        jar.saveFromResponse(responseUrl, listOf(rootCookie, videoCookie))

        val cookies = jar.loadForRequest("https://cdn.example/video/segment.ts".toHttpUrl())
        assertEquals(setOf("root", "video"), cookies.filter { it.name == "session" }.map { it.value }.toSet())
    }

    @Test
    fun `expired response cookie removes cached identity`() {
        val jar = WebViewCookieJar(FakeCookieStore())
        val url = "https://cdn.example/master.m3u8".toHttpUrl()
        val fresh = Cookie.Builder()
            .name("session")
            .value("fresh")
            .hostOnlyDomain("cdn.example")
            .path("/")
            .build()
        val expired = Cookie.Builder()
            .name("session")
            .value("deleted")
            .hostOnlyDomain("cdn.example")
            .path("/")
            .expiresAt(0L)
            .build()

        jar.saveFromResponse(url, listOf(fresh))
        jar.saveFromResponse(url, listOf(expired))

        assertTrue(jar.loadForRequest(url).none { it.name == "session" })
    }

    private class FakeCookieStore(
        private val cookies: Map<String, String> = emptyMap(),
    ) : BrowserCookieStore {
        val requestedUrls = mutableListOf<String>()
        val savedCookies = mutableListOf<Pair<String, String>>()

        override fun get(url: String): String? {
            requestedUrls += url
            return cookies[url]
        }

        override fun set(url: String, cookie: String) {
            savedCookies += url to cookie
        }
    }
}
