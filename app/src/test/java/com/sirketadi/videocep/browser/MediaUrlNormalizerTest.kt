package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaUrlNormalizerTest {
    @Test
    fun `instagram byte range parameters are removed from downloadable url`() {
        assertEquals(
            "https://scontent.cdninstagram.com/video.mp4?token=abc",
            MediaUrlNormalizer.normalize(
                "https://scontent.cdninstagram.com/video.mp4?bytestart=0&byteend=999&token=abc",
            ),
        )
    }

    @Test
    fun `range-like parameters on unrelated sites are preserved`() {
        val url = "https://cdn.example/video.mp4?range=preview"
        assertEquals(url, MediaUrlNormalizer.normalize(url))
    }
}
