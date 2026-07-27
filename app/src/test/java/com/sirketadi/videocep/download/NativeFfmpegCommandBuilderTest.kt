package com.sirketadi.videocep.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeFfmpegCommandBuilderTest {
    @Test
    fun `remux preserves request context and copies streams`() {
        val command = NativeFfmpegCommandBuilder.remux(
            inputUrl = "https://cdn.example/master.m3u8?token=secret",
            headers = mapOf(
                "User-Agent" to "Browser UA",
                "Referer" to "https://page.example/watch",
                "Cookie" to "session=valid",
                "Origin" to "https://page.example",
                "Range" to "bytes=10-",
            ),
            outputPath = "/tmp/output.part",
        ).toList()

        assertEquals("Browser UA", command[command.indexOf("-user_agent") + 1])
        assertEquals("https://page.example/watch", command[command.indexOf("-referer") + 1])
        val headerBlock = command[command.indexOf("-headers") + 1]
        assertTrue(headerBlock.contains("Cookie: session=valid"))
        assertTrue(headerBlock.contains("Origin: https://page.example"))
        assertFalse(headerBlock.contains("Range:"))
        assertTrue(command.windowed(2).contains(listOf("-c", "copy")))
        assertTrue(command.contains("https://cdn.example/master.m3u8?token=secret"))
    }

    @Test
    fun `merge applies independent headers to both inputs`() {
        val command = NativeFfmpegCommandBuilder.merge(
            videoUrl = "https://video.example/track",
            videoHeaders = mapOf("Authorization" to "Bearer video"),
            audioUrl = "https://audio.example/track",
            audioHeaders = mapOf("Authorization" to "Bearer audio"),
            outputPath = "/tmp/output.part",
        ).toList()

        val headerBlocks = command.mapIndexedNotNull { index, value ->
            command.getOrNull(index + 1).takeIf { value == "-headers" }
        }
        assertEquals(2, headerBlocks.size)
        assertTrue(headerBlocks[0].contains("Bearer video"))
        assertTrue(headerBlocks[1].contains("Bearer audio"))
        assertTrue(command.windowed(2).contains(listOf("-map", "0:v:0")))
        assertTrue(command.windowed(2).contains(listOf("-map", "1:a:0")))
    }

    @Test
    fun `header values cannot inject another ffmpeg header`() {
        val command = NativeFfmpegCommandBuilder.remux(
            inputUrl = "https://cdn.example/video",
            headers = mapOf("Cookie" to "safe=1\r\nInjected: bad"),
            outputPath = "/tmp/output.part",
        ).toList()

        val headerBlock = command[command.indexOf("-headers") + 1]
        assertFalse(headerBlock.contains("\r\nInjected:"))
        assertTrue(headerBlock.contains("safe=1Injected: bad"))
    }
}
