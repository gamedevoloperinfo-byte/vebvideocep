package com.sirketadi.videocep.download

import androidx.work.NetworkType
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadNetworkConstraintTest {
    @Test
    fun `uses any connection unless wifi only is enabled`() {
        assertEquals(NetworkType.CONNECTED, DownloadEnqueuer.requiredNetworkType(wifiOnly = false))
        assertEquals(NetworkType.UNMETERED, DownloadEnqueuer.requiredNetworkType(wifiOnly = true))
    }
}
