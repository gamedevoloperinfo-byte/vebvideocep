package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteRequestContextStoreTest {
    @Test
    fun `x tokens captured from api request are reused for twimg media`() {
        val store = SiteRequestContextStore()
        store.observe(
            pageUrl = "https://x.com/user/status/1",
            requestUrl = "https://api.x.com/2/timeline",
            headers = mapOf(
                "authorization" to "Bearer token",
                "x-csrf-token" to "csrf",
            ),
        )

        val enriched = store.enrich(
            pageUrl = "https://x.com/user/status/1",
            mediaUrl = "https://video.twimg.com/ext_tw_video/1/pu/vid/720x1280/a.mp4",
            captured = mapOf("Referer" to "https://x.com/"),
        )

        assertEquals("Bearer token", enriched["authorization"])
        assertEquals("csrf", enriched["x-csrf-token"])
    }

    @Test
    fun `tokens never cross unrelated site families`() {
        val store = SiteRequestContextStore()
        store.observe(
            pageUrl = "https://m.facebook.com/watch",
            requestUrl = "https://www.facebook.com/api/graphql",
            headers = mapOf("x-asbd-id" to "129477"),
        )

        val enriched = store.enrich(
            pageUrl = "https://m.facebook.com/watch",
            mediaUrl = "https://unrelated.example/video.mp4",
            captured = emptyMap(),
        )

        assertFalse(enriched.keys.any { it.equals("x-asbd-id", ignoreCase = true) })
    }

    @Test
    fun `request header wins over previously captured value`() {
        val store = SiteRequestContextStore()
        store.observe(
            pageUrl = "https://www.instagram.com/reels/1",
            requestUrl = "https://www.instagram.com/api/v1/feed",
            headers = mapOf("X-CSRFToken" to "old"),
        )

        val enriched = store.enrich(
            pageUrl = "https://www.instagram.com/reels/1",
            mediaUrl = "https://scontent.cdninstagram.com/video.mp4",
            captured = mapOf("x-csrftoken" to "new"),
        )

        assertEquals("new", enriched.entries.single {
            it.key.equals("x-csrftoken", ignoreCase = true)
        }.value)
    }
}

// Additional production-context tests are kept in a separate class so the
// original behavioral coverage remains easy to read.
class SiteRequestContextIsolationTest {
    @Test
    fun `instagram headers never leak into facebook family`() {
        val store = SiteRequestContextStore()
        store.observe(
            pageUrl = "https://www.instagram.com/reel/A/",
            requestUrl = "https://www.instagram.com/api/graphql",
            headers = mapOf(
                "X-IG-App-ID" to "instagram-app",
                "X-CSRFToken" to "instagram-csrf",
            ),
        )

        val facebook = store.enrich(
            pageUrl = "https://www.facebook.com/watch",
            mediaUrl = "https://video.fbcdn.net/video.mp4",
            captured = emptyMap(),
        )

        assertFalse(facebook.keys.any { it.equals("X-IG-App-ID", true) })
        assertFalse(facebook.keys.any { it.equals("X-CSRFToken", true) })
    }

    @Test
    fun `expired context is not reused`() {
        var now = 1_000L
        val store = SiteRequestContextStore(clock = { now })
        store.observe(
            pageUrl = "https://www.instagram.com/reel/A/",
            requestUrl = "https://www.instagram.com/api/graphql",
            headers = mapOf("X-ASBD-ID" to "captured"),
        )

        now += SiteRequestContextStore.DEFAULT_CONTEXT_TTL_MS + 1L

        assertTrue(
            store.snapshot(
                "https://www.instagram.com/reel/A/",
                SiteRequestContextStore.DEFAULT_CONTEXT_TTL_MS,
            ).isEmpty(),
        )
    }
}
