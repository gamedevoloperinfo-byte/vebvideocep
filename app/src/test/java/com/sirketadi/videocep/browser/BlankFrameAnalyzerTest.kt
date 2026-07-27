package com.sirketadi.videocep.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlankFrameAnalyzerTest {
    @Test
    fun `recognizes an entirely white frame`() {
        val pixels = IntArray(10_000) { 0xffffffff.toInt() }

        assertTrue(BlankFrameAnalyzer.analyze(pixels).isVisuallyBlank)
    }

    @Test
    fun `recognizes a uniform near-white frame`() {
        val pixels = IntArray(10_000) { 0xfffafafa.toInt() }

        assertTrue(BlankFrameAnalyzer.analyze(pixels).isVisuallyBlank)
    }

    @Test
    fun `does not classify visible dark content as blank`() {
        val pixels = IntArray(10_000) { index ->
            if (index < 100) 0xff202020.toInt() else 0xffffffff.toInt()
        }

        assertFalse(BlankFrameAnalyzer.analyze(pixels).isVisuallyBlank)
    }

    @Test
    fun `recognizes sparse near-white failed social page from field log`() {
        val pixels = IntArray(10_000) { index ->
            if (index < 150) 0xffe8e8e8.toInt() else 0xffffffff.toInt()
        }

        assertTrue(BlankFrameAnalyzer.analyze(pixels).isVisuallyBlank)
    }

    @Test
    fun `does not classify an empty sample as blank`() {
        assertFalse(BlankFrameAnalyzer.analyze(intArrayOf()).isVisuallyBlank)
    }
}
