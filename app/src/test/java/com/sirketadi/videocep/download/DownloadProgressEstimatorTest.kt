package com.sirketadi.videocep.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadProgressEstimatorTest {
    @Test
    fun `estimates remaining time from bytes and current speed`() {
        assertEquals(5L, DownloadProgressEstimator.fromBytes(500, 1_000, 100))
        assertEquals(0L, DownloadProgressEstimator.fromBytes(1_000, 1_000, 100))
        assertNull(DownloadProgressEstimator.fromBytes(500, null, 100))
        assertNull(DownloadProgressEstimator.fromBytes(500, 1_000, 0))
    }

    @Test
    fun `estimates remaining time from adaptive export progress`() {
        assertEquals(30L, DownloadProgressEstimator.fromProgress(25, 10_000))
        assertEquals(0L, DownloadProgressEstimator.fromProgress(100, 10_000))
        assertNull(DownloadProgressEstimator.fromProgress(0, 10_000))
    }
}
