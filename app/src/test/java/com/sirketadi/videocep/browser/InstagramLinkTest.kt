package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramLinkTest {
    @Test
    fun `extracts reel url from shared text`() {
        assertEquals(
            "https://www.instagram.com/reel/ABC123/?igsh=test",
            extractInstagramUrl(
                "Bu reels videosuna bak: https://www.instagram.com/reel/ABC123/?igsh=test",
            ),
        )
    }

    @Test
    fun `rejects instagram profile url`() {
        assertNull(extractInstagramUrl("https://www.instagram.com/example/"))
    }

    @Test
    fun `rejects lookalike domain`() {
        assertNull(extractInstagramUrl("https://instagram.com.example/reel/ABC/"))
    }
}
