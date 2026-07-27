package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class MediaJavascriptBridgeFacebookTest {
    @Test
    fun `facebook bridge emits one complete fab request`() {
        var captured: FacebookFabRequest? = null
        var callbackCount = 0
        val bridge = MediaJavascriptBridge(
            pageUrlProvider = { "https://www.facebook.com/" },
            onCandidate = {},
            onSubtitle = {},
            onFacebookVideoDownloadRequested = {
                callbackCount++
                captured = it
            },
            onFacebookDashManifest = {},
        )

        bridge.requestDownloadForFacebookVideo(
            """{
              "contextId":"ctx-A",
              "playbackSessionId":"play-A",
              "domVideoId":"video-A",
              "platformMediaId":"101",
              "postId":"102",
              "permalink":"https://www.facebook.com/reel/101",
              "requestGroupId":"req-A",
              "elementGeneration":3,
              "clickedAt":99
            }""".trimIndent(),
        )

        assertEquals(1, callbackCount)
        assertNotNull(captured)
        assertEquals("ctx-A", captured?.contextId)
        assertEquals("101", captured?.platformMediaId)
        assertEquals("102", captured?.postId)
        assertEquals("req-A", captured?.requestGroupId)
        assertEquals(3L, captured?.elementGeneration)
    }

    @Test
    fun `inline dash goes through native manifest callback without blob url`() {
        var captured: FacebookInlineDashPayload? = null
        val bridge = MediaJavascriptBridge(
            pageUrlProvider = { "https://www.facebook.com/reel/101" },
            onCandidate = {},
            onSubtitle = {},
            onFacebookVideoDownloadRequested = {},
            onFacebookDashManifest = { captured = it },
        )
        val manifest = "<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\"></MPD>"

        bridge.reportFacebookDashManifest(
            """{
              "manifest":${org.json.JSONObject.quote(manifest)},
              "mediaContextId":"ctx-A",
              "platformMediaId":"101",
              "requestGroupId":"req-A",
              "pageUrl":"https://www.facebook.com/reel/101",
              "reportedAt":10
            }""".trimIndent(),
        )

        assertNotNull(captured)
        assertEquals(manifest, captured?.manifest)
        assertEquals("ctx-A", captured?.mediaContextId)
        assertEquals("req-A", captured?.requestGroupId)
    }
}
