package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class EmbeddedMediaUrlExtractorTest {
    @Test
    fun `extracts escaped media urls from json response`() {
        val body = """
            {"playbackUrl":"https:\/\/video.twimg.com\/ext_tw_video\/1\/pu\/vid\/720x1280\/clip.mp4?token=a\u0026b=c"}
        """.trimIndent()

        assertEquals(
            listOf("https://video.twimg.com/ext_tw_video/1/pu/vid/720x1280/clip.mp4?token=a&b=c"),
            EmbeddedMediaUrlExtractor.extractFromText(body),
        )
    }

    @Test
    fun `extracts encoded absolute media bootstrap url without knowing parameter name`() {
        val embedded = "https://cdn.example/video/master.txt?token=abc"
        val outer = "https://telemetry.example/pixel.gif?payload=" +
            URLEncoder.encode(embedded, Charsets.UTF_8.name())

        assertEquals(listOf(embedded), EmbeddedMediaUrlExtractor.extract(outer))
    }

    @Test
    fun `recognizes extensionless Instagram CDN video url`() {
        val mediaUrl = "https://scontent.cdninstagram.com/o1/v/t16/f2/video-resource?token=abc"
        val body = """{"video_url":"$mediaUrl"}"""

        assertEquals(
            listOf(mediaUrl),
            EmbeddedMediaUrlExtractor.extractFromText(body),
        )
    }

    @Test
    fun `does not classify Instagram static assets as media`() {
        val body = """
            <script src="https://static.cdninstagram.com/rsrc.php/app.js"></script>
            <img src="https://static.cdninstagram.com/rsrc.php/icon.webp">
        """.trimIndent()

        assertTrue(EmbeddedMediaUrlExtractor.extractFromText(body).isEmpty())
    }

    @Test
    fun `rejects non-http and malformed values`() {
        val result = EmbeddedMediaUrlExtractor.extract(
            "https://example.test/api?a=javascript%3Aalert(1)&b=%2Frelative",
        )

        assertTrue(result.isEmpty())
    }
}
