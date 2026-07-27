package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaResponseDetectorTest {
    @Test
    fun `detects hls signature behind text extension`() {
        val detected = MediaResponseDetector.detect(
            url = "https://cdn.example/video/master.txt",
            contentType = "text/plain; charset=utf-8",
            prefix = "\uFEFF  #EXTM3U\n#EXT-X-VERSION:6".toByteArray(),
        )

        assertEquals(MediaKind.HLS, detected?.kind)
        assertEquals("application/vnd.apple.mpegurl", detected?.mimeType)
    }

    @Test
    fun `detects namespaced dash signature behind extensionless endpoint`() {
        val detected = MediaResponseDetector.detect(
            url = "https://cdn.example/playback",
            contentType = "application/octet-stream",
            prefix = "<?xml version=\"1.0\"?><dash:MPD type=\"static\">".toByteArray(),
        )

        assertEquals(MediaKind.DASH, detected?.kind)
    }

    @Test
    fun `does not promote ordinary text response`() {
        assertNull(
            MediaResponseDetector.detect(
                url = "https://api.example/data",
                contentType = "text/plain",
                prefix = "ordinary response".toByteArray(),
            ),
        )
    }

    @Test
    fun `probes opaque xhr but skips static assets and main frames`() {
        assertTrue(
            MediaResponseDetector.shouldProbe(
                url = "https://cdn.example/video/master.txt",
                method = "GET",
                isMainFrame = false,
                headers = mapOf("Sec-Fetch-Dest" to "empty"),
            ),
        )
        assertFalse(
            MediaResponseDetector.shouldProbe(
                url = "https://cdn.example/app.js",
                method = "GET",
                isMainFrame = false,
                headers = emptyMap(),
            ),
        )
        assertFalse(
            MediaResponseDetector.shouldProbe(
                url = "https://example.test/",
                method = "GET",
                isMainFrame = true,
                headers = emptyMap(),
            ),
        )
    }
}
