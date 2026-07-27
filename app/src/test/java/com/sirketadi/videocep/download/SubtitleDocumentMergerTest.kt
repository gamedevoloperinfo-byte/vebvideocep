package com.sirketadi.videocep.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleDocumentMergerTest {
    @Test
    fun `keeps cues from ordinary webvtt documents`() {
        val result = SubtitleDocumentMerger.mergeWebVtt(
            listOf(
                """
                WEBVTT

                00:01.000 --> 00:02.500
                Birinci
                """.trimIndent(),
                """
                WEBVTT

                00:03.000 --> 00:04.000
                İkinci
                """.trimIndent()
            )
        )

        assertTrue(result.startsWith("WEBVTT\n\n"))
        assertTrue(result.contains("00:00:01.000 --> 00:00:02.500"))
        assertTrue(result.contains("00:00:03.000 --> 00:00:04.000"))
    }

    @Test
    fun `aligns segmented cues using mpeg timestamp maps`() {
        val result = SubtitleDocumentMerger.mergeWebVtt(
            listOf(
                """
                WEBVTT
                X-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:900000

                00:01.000 --> 00:02.000
                Birinci
                """.trimIndent(),
                """
                WEBVTT
                X-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:1350000

                00:00.000 --> 00:01.000
                İkinci
                """.trimIndent()
            )
        )

        assertTrue(result.contains("00:00:05.000 --> 00:00:06.000"))
        assertFalse(result.contains("X-TIMESTAMP-MAP"))
    }

    @Test
    fun `deduplicates cues repeated across adjacent segments`() {
        val cue = "WEBVTT\n\n00:01.000 --> 00:02.000\nAynı"
        val result = SubtitleDocumentMerger.mergeWebVtt(listOf(cue, cue))

        assertEquals(1, Regex("Aynı").findAll(result).count())
    }
}
