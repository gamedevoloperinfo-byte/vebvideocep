package com.sirketadi.videocep.browser

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FacebookContextIsolationTest {
    @Test
    fun `context A snapshot never returns context B`() = runBlocking {
        val store = CandidateStore(
            sessionId = "test",
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        val generation = store.getCurrentSessionGeneration()
        store.recordCandidate(candidate("a", "A", "101", "req-A"), generation)
        store.recordCandidate(candidate("b", "B", "202", "req-B"), generation)
        delay(50)

        val result = store.snapshotForFacebookRequest(
            fabRequest(contextId = "A", platformId = "101", requestGroupId = "req-A"),
        )

        assertEquals(listOf("https://video.xx.fbcdn.net/a.mp4"), result.map(MediaCandidate::url))
        store.close()
    }

    @Test
    fun `assigned and unassigned versions of the same url are not merged`() = runBlocking {
        val store = CandidateStore(
            sessionId = "test",
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        val generation = store.getCurrentSessionGeneration()
        val url = "https://video.xx.fbcdn.net/shared.mp4"
        store.recordCandidate(
            MediaCandidate(
                url = url,
                pageUrl = "https://www.facebook.com/",
                kind = MediaKind.DIRECT,
                source = "webview-request",
            ),
            generation,
        )
        store.recordCandidate(
            MediaCandidate(
                url = url,
                pageUrl = "https://www.facebook.com/reel/101",
                kind = MediaKind.DIRECT,
                source = "facebook-graphql-hd",
                mediaContextId = "A",
                platformMediaId = "101",
            ),
            generation,
        )
        delay(50)

        assertEquals(2, store.snapshot().size)
        assertEquals(
            1,
            store.snapshotForFacebookRequest(fabRequest("A", "101", null)).size,
        )
        store.close()
    }

    @Test
    fun `coordinator passes only exact context candidates to resolver`() = runBlocking {
        val store = CandidateStore(
            sessionId = "test",
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        val generation = store.getCurrentSessionGeneration()
        store.recordCandidate(candidate("a", "A", "101", "req-A"), generation)
        store.recordCandidate(candidate("b", "B", "202", "req-B"), generation)
        delay(50)

        var resolverInput: List<MediaCandidate> = emptyList()
        val recordingResolver = object : UniversalMediaResolver(NetworkMediaResolver(OkHttpClient())) {
            override suspend fun resolve(
                candidates: List<MediaCandidate>,
                inlineDashManifests: List<FacebookInlineDashPayload>,
                capturedSubtitles: List<MediaSubtitle>,
                userAgent: String,
                currentMediaTitle: String?,
                cookieProvider: (String) -> String?,
            ): UniversalMediaResolver.Result {
                resolverInput = candidates
                return UniversalMediaResolver.Result(
                    variants = candidates.map {
                        MediaVariant(
                            url = it.url,
                            pageUrl = it.pageUrl,
                            title = "Test",
                            kind = it.kind,
                            headers = it.headers,
                            mediaContextId = it.mediaContextId,
                            platformMediaId = it.platformMediaId,
                            requestGroupId = it.requestGroupId,
                        )
                    },
                    message = null,
                )
            }
        }
        val coordinator = FacebookVideoDownloadCoordinator(
            candidateStore = store,
            inlineDashStore = FacebookInlineDashStore(),
            resolver = recordingResolver,
        )

        val result = coordinator.resolve(
            request = fabRequest("A", "101", "req-A"),
            capturedSubtitles = emptyList(),
            userAgent = "test",
            currentMediaTitle = "Video A",
            cookieProvider = { null },
        )

        assertTrue(result is FacebookVideoDownloadCoordinator.Result.Resolved)
        assertEquals(listOf("A"), resolverInput.mapNotNull(MediaCandidate::mediaContextId).distinct())
        assertFalse(resolverInput.any { it.mediaContextId == "B" })
        store.close()
    }

    @Test
    fun `request registry keeps request groups and media urls isolated`() {
        var now = 1_000L
        val registry = FacebookRequestContextRegistry("session") { now }
        registry.registerCandidate(candidate("a", "A", "101", "req-A"))
        registry.registerCandidate(candidate("b", "B", "202", "req-B"))

        assertEquals("A", registry.resolve("https://video.xx.fbcdn.net/a.mp4")?.mediaContextId)
        assertEquals("B", registry.resolve("https://video.xx.fbcdn.net/b.mp4")?.mediaContextId)
        assertEquals(
            "A",
            registry.resolve("https://video.xx.fbcdn.net/unseen.mp4", requestGroupId = "req-A")
                ?.mediaContextId,
        )

        registry.startTargetedCapture(
            FacebookTargetedCapture(
                browserSessionId = "session",
                mediaContextId = "A",
                platformMediaId = "101",
                postId = "101",
                permalink = "https://www.facebook.com/reel/101",
                requestGroupId = "target-A",
                startedAt = now,
                expiresAt = now + 5_000L,
            ),
        )
        assertEquals(
            "A",
            registry.resolve("https://video.xx.fbcdn.net/targeted.mp4")?.mediaContextId,
        )
        assertNull(registry.resolve("https://www.facebook.com/api/graphql"))

        now += 130_000L
        assertNull(registry.resolve("https://video.xx.fbcdn.net/a.mp4"))
    }

    @Test
    fun `inline dash store refuses another explicit context`() {
        val store = FacebookInlineDashStore { 10_000L }
        store.put(
            FacebookInlineDashPayload(
                manifest = "<MPD></MPD>",
                mediaContextId = "A",
                platformMediaId = "101",
                postId = "101",
                permalink = "https://www.facebook.com/reel/101",
                requestGroupId = "req-A",
                pageUrl = "https://www.facebook.com/reel/101",
                reportedAt = 10_000L,
            ),
        )

        assertEquals(1, store.snapshotForContext("A", "101", "101").size)
        assertTrue(store.snapshotForContext("B", "202", "202").isEmpty())
    }

    private fun candidate(
        suffix: String,
        contextId: String,
        platformId: String,
        requestGroupId: String,
    ) = MediaCandidate(
        url = "https://video.xx.fbcdn.net/$suffix.mp4",
        pageUrl = "https://www.facebook.com/reel/$platformId",
        kind = MediaKind.DIRECT,
        source = "facebook-graphql-hd",
        observedInWebView = true,
        mediaContextId = contextId,
        platformMediaId = platformId,
        postId = platformId,
        requestGroupId = requestGroupId,
    )

    private fun fabRequest(
        contextId: String,
        platformId: String?,
        requestGroupId: String?,
    ) = FacebookFabRequest(
        contextId = contextId,
        playbackSessionId = null,
        domVideoId = null,
        platformMediaId = platformId,
        postId = platformId,
        permalink = platformId?.let { "https://www.facebook.com/reel/$it" },
        sourceFingerprint = null,
        containerFingerprint = null,
        requestGroupId = requestGroupId,
        elementGeneration = 1,
        pageUrl = "https://www.facebook.com/",
        clickedAt = 1L,
    )
}
