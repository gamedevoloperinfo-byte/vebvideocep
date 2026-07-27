package com.sirketadi.videocep.browser.instagram

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstagramUrlNormalizerTest {
    private val normalizer = InstagramUrlNormalizer(OkHttpClient())

    @Test
    fun `normalizes reel and removes tracking query`() {
        val result = normalizer.normalizeWithoutNetwork(
            "Bak: https://m.instagram.com/reels/AbC_123/?igsh=test&utm_source=x",
        )

        assertEquals(InstagramUrlType.REEL, result?.type)
        assertEquals("AbC_123", result?.shortcode)
        assertEquals("https://www.instagram.com/reel/AbC_123/", result?.canonicalUrl)
    }

    @Test
    fun `normalizes post tv and story urls`() {
        assertEquals(
            "https://www.instagram.com/p/POST123/",
            normalizer.normalizeWithoutNetwork("https://instagram.com/p/POST123/")?.canonicalUrl,
        )
        assertEquals(
            "https://www.instagram.com/tv/TV123/",
            normalizer.normalizeWithoutNetwork("https://www.instagram.com/tv/TV123/")?.canonicalUrl,
        )
        assertEquals(
            "https://www.instagram.com/stories/example.user/123456/",
            normalizer.normalizeWithoutNetwork(
                "https://www.instagram.com/stories/example.user/123456/?utm_source=share",
            )?.canonicalUrl,
        )
    }

    @Test
    fun `rejects profile lookalike unsafe scheme and nonstandard port`() {
        assertNull(normalizer.normalizeWithoutNetwork("https://www.instagram.com/example/"))
        assertNull(normalizer.normalizeWithoutNetwork("https://instagram.com.example/reel/ABC/"))
        assertNull(normalizer.normalizeWithoutNetwork("file://instagram.com/reel/ABC/"))
        assertNull(normalizer.normalizeWithoutNetwork("https://www.instagram.com:8443/reel/ABC/"))
    }
    @Test
    fun `share page canonical link is extracted regardless of attribute order`() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val html = """
                    <html><head>
                      <link href='https://www.instagram.com/reel/CANON123/' data-extra='1' rel='alternate canonical'>
                    </head></html>
                """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(html.toResponseBody("text/html".toMediaType()))
                    .build()
            }
            .build()

        val result = InstagramUrlNormalizer(client)
            .normalize("https://www.instagram.com/share/reel/example")
            .getOrThrow()

        assertEquals("https://www.instagram.com/reel/CANON123/", result.canonicalUrl)
    }

    @Test
    fun `network failure is preserved for user facing error mapping`() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor { throw IOException("offline") }
            .build()

        val result = InstagramUrlNormalizer(client)
            .normalize("https://www.instagram.com/share/reel/example")

        assertTrue(result.exceptionOrNull() is IOException)
    }

}
