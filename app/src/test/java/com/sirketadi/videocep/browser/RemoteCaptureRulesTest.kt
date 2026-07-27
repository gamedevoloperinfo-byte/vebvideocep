package com.sirketadi.videocep.browser

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCaptureRulesTest {
    @After
    fun tearDown() {
        RemoteCaptureRules.resetForTest()
    }

    @Test
    fun `forces a matching site request without matching unrelated pages`() {
        assertTrue(
            RemoteCaptureRules.installForTest(
                """
                {
                  "schemaVersion": 1,
                  "revision": 4,
                  "refreshHours": 24,
                  "forceProbeRules": [{
                    "id": "example",
                    "pageHostSuffixes": ["example.com"],
                    "pageUrlPatterns": ["/watch/"],
                    "urlPatterns": ["/playback/"]
                  }]
                }
                """.trimIndent(),
            ),
        )

        assertTrue(
            RemoteCaptureRules.shouldForceProbe(
                "https://m.example.com/watch/1",
                "https://cdn.invalid/playback/manifest",
            ),
        )
        assertFalse(
            RemoteCaptureRules.shouldForceProbe(
                "https://unrelated.com/watch/1",
                "https://cdn.invalid/playback/manifest",
            ),
        )
    }

    @Test
    fun `rejects unknown schema and oversized patterns`() {
        assertFalse(
            RemoteCaptureRules.installForTest(
                """{"schemaVersion":2,"revision":1,"forceProbeRules":[]}""",
            ),
        )
        val oversized = "a".repeat(1_025)
        assertFalse(
            RemoteCaptureRules.installForTest(
                """
                {
                  "schemaVersion":1,
                  "revision":1,
                  "forceProbeRules":[{
                    "id":"bad",
                    "pageHostSuffixes":[],
                    "urlPatterns":["$oversized"]
                  }]
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reject list is applied independently from probe rules`() {
        assertTrue(
            RemoteCaptureRules.installForTest(
                """
                {
                  "schemaVersion":1,
                  "revision":2,
                  "rejectUrlPatterns":["/interstitial\\?"],
                  "forceProbeRules":[]
                }
                """.trimIndent(),
            ),
        )

        assertTrue(RemoteCaptureRules.shouldReject("https://example.com/interstitial?ad=1"))
        assertFalse(RemoteCaptureRules.shouldReject("https://example.com/movie.mp4"))
    }
}
