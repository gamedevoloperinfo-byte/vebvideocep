package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaVariantPostProcessorTest {
    @Test
    fun `combines explicit audio and video tracks without domain rules`() {
        val videoHeaders = mapOf("Referer" to "https://page.example/watch")
        val audioHeaders = mapOf("Authorization" to "Bearer audio")
        val variants = listOf(
            variant("https://media.example/video-720", "video/mp4", "session", videoHeaders, 720),
            variant("https://media.example/video-1080", "video/mp4", "session", videoHeaders, 1080),
            variant("https://audio.example/track", "audio/mp4", "session", audioHeaders),
        )

        val result = MediaVariantPostProcessor.combineSeparateTracks(variants)

        assertEquals(listOf(1080, 720), result.map { it.height })
        result.forEach {
            assertEquals(MediaKind.MERGE_REQUIRED, it.kind)
            assertEquals("https://audio.example/track", it.audioUrl)
            assertEquals(audioHeaders, it.audioHeaders)
        }
    }

    @Test
    fun `does not combine tracks from different pages without a shared playback session`() {
        val video = variant("https://media.example/video", "video/mp4", null, emptyMap(), 720).copy(pageUrl = "https://page.a")
        val audio = variant("https://media.example/audio", "audio/mp4", null, emptyMap()).copy(pageUrl = "https://page.b")

        val result = MediaVariantPostProcessor.combineSeparateTracks(listOf(video, audio))

        assertEquals(2, result.size)
        result.forEach { assertNull(it.audioUrl) }
    }

    @Test
    fun `combines tracks from same page without playback session if timestamps are close`() {
        val video = variant("https://media.example/video", "video/mp4", null, emptyMap(), 720).copy(pageUrl = "https://page.a", timestamp = 1000L)
        val audio = variant("https://media.example/audio", "audio/mp4", null, emptyMap()).copy(pageUrl = "https://page.a", timestamp = 1100L)

        val result = MediaVariantPostProcessor.combineSeparateTracks(listOf(video, audio))

        assertEquals(1, result.size)
        assertEquals("https://media.example/audio", result.first().audioUrl)
    }

    @Test
    fun `keeps ambiguous candidates instead of guessing from their urls`() {
        val first = variant("https://media.example/a", null, "session", emptyMap())
        val second = variant("https://media.example/b", null, "session", emptyMap())

        val result = MediaVariantPostProcessor.combineSeparateTracks(listOf(first, second))

        assertEquals(2, result.size)
        result.forEach { assertEquals(MediaKind.DIRECT, it.kind) }
    }

    private fun variant(
        url: String,
        mimeType: String?,
        playbackSessionId: String?,
        headers: Map<String, String>,
        height: Int? = null,
    ) = MediaVariant(
        url = url,
        title = height?.let { "${it}p" } ?: "Track",
        kind = MediaKind.DIRECT,
        headers = headers,
        height = height,
        mimeType = mimeType,
        playbackSessionId = playbackSessionId,
    )
}
