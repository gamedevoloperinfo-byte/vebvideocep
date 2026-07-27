package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaVariantPostProcessorContextTest {
    @Test
    fun `same facebook context merges separate tracks even when request groups differ`() {
        val video = MediaVariant(
            url = "https://video.xx.fbcdn.net/video.mp4",
            pageUrl = "https://www.facebook.com/reel/101",
            title = "720p",
            kind = MediaKind.DASH,
            headers = emptyMap(),
            height = 720,
            mimeType = "video/mp4",
            mediaContextId = "ctx-A",
            platformMediaId = "101",
            requestGroupId = "video-request",
            capability = MediaCapability(
                mediaKind = MediaKind.DASH,
                hasVideo = true,
                hasAudio = false,
                requiresMerge = true,
                requiresCookie = false,
                requiresReferer = false,
                requiresOrigin = false,
            ),
        )
        val audio = MediaVariant(
            url = "https://video.xx.fbcdn.net/audio.m4a",
            pageUrl = "https://www.facebook.com/reel/101",
            title = "Audio",
            kind = MediaKind.DASH,
            headers = emptyMap(),
            mimeType = "audio/mp4",
            mediaContextId = "ctx-A",
            platformMediaId = "101",
            requestGroupId = "audio-request",
            capability = MediaCapability(
                mediaKind = MediaKind.DASH,
                hasVideo = false,
                hasAudio = true,
                requiresMerge = true,
                requiresCookie = false,
                requiresReferer = false,
                requiresOrigin = false,
            ),
        )

        val result = MediaVariantPostProcessor.combineSeparateTracks(listOf(video, audio))

        assertEquals(1, result.size)
        assertEquals(MediaKind.MERGE_REQUIRED, result.single().kind)
        assertEquals(audio.url, result.single().audioUrl)
        assertTrue(result.single().mediaContextId == "ctx-A")
    }

    @Test
    fun `different facebook contexts never merge`() {
        val video = MediaVariant(
            url = "https://video.xx.fbcdn.net/a-video.mp4",
            title = "A video",
            kind = MediaKind.DASH,
            headers = emptyMap(),
            mimeType = "video/mp4",
            mediaContextId = "ctx-A",
        )
        val audio = MediaVariant(
            url = "https://video.xx.fbcdn.net/b-audio.m4a",
            title = "B audio",
            kind = MediaKind.DASH,
            headers = emptyMap(),
            mimeType = "audio/mp4",
            mediaContextId = "ctx-B",
        )

        val result = MediaVariantPostProcessor.combineSeparateTracks(listOf(video, audio))

        assertEquals(2, result.size)
        assertTrue(result.none { it.kind == MediaKind.MERGE_REQUIRED })
    }
}
