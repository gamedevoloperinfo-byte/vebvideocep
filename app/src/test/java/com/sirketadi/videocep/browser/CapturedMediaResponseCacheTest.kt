package com.sirketadi.videocep.browser

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CapturedMediaResponseCacheTest {
    @After
    fun tearDown() {
        CapturedMediaResponseCache.clear()
    }

    @Test
    fun `returns a defensive copy before ttl expires`() {
        val body = "#EXTM3U\nsegment.ts".toByteArray()
        CapturedMediaResponseCache.put(
            requestUrl = "https://example.com/master.txt",
            resolvedUrl = "https://cdn.example.com/master.txt",
            contentType = "application/vnd.apple.mpegurl",
            body = body,
            now = 1_000L,
        )

        val entry = CapturedMediaResponseCache.get(
            "https://example.com/master.txt",
            now = 2_000L,
        )!!
        entry.body[0] = 0
        val second = CapturedMediaResponseCache.get(
            "https://cdn.example.com/master.txt",
            now = 2_000L,
        )!!

        assertEquals("https://cdn.example.com/master.txt", second.resolvedUrl)
        assertArrayEquals(body, second.body)
    }

    @Test
    fun `expires old manifests`() {
        CapturedMediaResponseCache.put(
            requestUrl = "https://example.com/master.m3u8",
            resolvedUrl = "https://example.com/master.m3u8",
            contentType = "application/vnd.apple.mpegurl",
            body = "#EXTM3U".toByteArray(),
            now = 1_000L,
        )

        assertNull(
            CapturedMediaResponseCache.get(
                "https://example.com/master.m3u8",
                now = 121_001L,
            ),
        )
    }
}
