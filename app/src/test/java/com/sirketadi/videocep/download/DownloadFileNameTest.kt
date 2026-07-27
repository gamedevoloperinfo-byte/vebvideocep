package com.sirketadi.videocep.download

import com.sirketadi.videocep.browser.MediaKind
import com.sirketadi.videocep.browser.MediaSubtitle
import com.sirketadi.videocep.browser.MediaVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFileNameTest {
    @Test
    fun `uses sanitized page title and selected quality`() {
        val name = DownloadEnqueuer.createFileName(
            MediaVariant(
                url = "https://cdn.example/video.mp4?token=secret",
                title = "1080p",
                mediaTitle = "Film: Bölüm / 1",
                kind = MediaKind.DIRECT,
                headers = emptyMap(),
                height = 1080,
            ),
        )

        assertEquals("Film Bölüm 1_1080p.mp4", name)
    }

    @Test
    fun `does not repeat quality already present in title`() {
        val name = DownloadEnqueuer.createFileName(
            MediaVariant(
                url = "https://cdn.example/playlist.m3u8",
                title = "720p",
                mediaTitle = "Örnek Film 720p",
                kind = MediaKind.HLS,
                headers = emptyMap(),
                height = 720,
            ),
        )

        assertEquals("Örnek Film 720p.mp4", name)
        assertTrue(name.length <= 120)
    }

    @Test
    fun `uses subtitle language and format for sidecar name`() {
        val name = DownloadEnqueuer.createSubtitleFileName(
            videoFileName = "Örnek Film 720p.mp4",
            subtitle = MediaSubtitle(
                url = "https://cdn.example/subtitle.m3u8?token=secret",
                label = "Türkçe",
                language = "TR-tr",
                mimeType = "text/vtt",
            ),
        )

        assertEquals("Örnek Film 720p.tr-tr.vtt", name)
    }
}
