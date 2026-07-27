package com.sirketadi.videocep.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserDiagnosticsTest {
    @Test
    fun `diagnostics remove query fragment and credentials`() {
        val json = BrowserDiagnostics.toSafeJson(
            BrowserDiagnosticsSnapshot(
                sessionId = "abc",
                url = "https://user:pass@example.com/watch?id=secret#token",
                profile = ProfileType.DEFAULT_MOBILE,
                loadState = "Interactive",
                captureLayers = emptySet(),
                probeCount = 1,
                blockedResourceCount = 2,
                rendererRecoveryAttempts = 0,
                timestamp = 3,
            ),
        )

        assertTrue(json.contains("https://example.com/watch"))
        assertFalse(json.contains("secret"))
        assertFalse(json.contains("pass"))
        assertFalse(json.contains("token"))
    }
}
