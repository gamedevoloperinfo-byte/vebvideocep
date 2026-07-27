package com.sirketadi.videocep.browser

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class CandidateStoreTest {

    @Test
    fun `accepted candidate is published for eager resolver`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val accepted = async(start = CoroutineStart.UNDISPATCHED) {
            store.acceptedCandidates.first()
        }

        store.recordCandidate(createCandidate(), store.getCurrentSessionGeneration())

        assertEquals("https://example.com/video.mp4", accepted.await().url)
    }

    @Test
    fun `playback activation preserves old candidates and filters correctly`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        val now = System.currentTimeMillis()
        store.recordCandidate(
            createCandidate(url = "https://cdn.example/old.mp4").copy(
                timestamp = now - 40_000L,
            ),
            generation,
        )
        store.recordCandidate(
            createCandidate(url = "https://cdn.example/current.mp4").copy(
                timestamp = now - 1_000L,
                playbackSessionId = "playback-1" // Needs explicit ID now
            ),
            generation,
        )
        delay(50)

        store.activatePlaybackSession("playback-1", now)

        val candidates = store.snapshot()
        assertEquals(2, candidates.size) // Both still exist in history
        
        // Count should be 1 because only current.mp4 has playbackSessionId = "playback-1"
        assertEquals(1, store.candidateCount.value)
    }

    @Test
    fun `active playback badge excludes candidates belonging to another video`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        val now = System.currentTimeMillis()
        store.recordCandidate(
            createCandidate(url = "https://cdn.example/first.mp4").copy(
                playbackSessionId = "first",
            ),
            generation,
        )
        store.recordCandidate(
            createCandidate(url = "https://cdn.example/second.mp4").copy(
                playbackSessionId = "second",
            ),
            generation,
        )
        delay(50)

        store.activatePlaybackSession("second", now)

        assertEquals(1, store.candidateCount.value)
        assertEquals(1, store.snapshot("first").size)
        assertEquals(1, store.snapshot("second").size)
    }

    @Test
    fun `passive response stays out of fab until explicitly tied to playback`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        store.recordCandidate(
            createCandidate().copy(source = "network-response"),
            generation,
        )
        delay(50)

        assertEquals(0, store.candidateCount.value)
        assertTrue(store.visibleSnapshot().isEmpty())

        // Explicitly tie it by recording a new candidate that merges with it and has playbackSessionId
        store.recordCandidate(
            createCandidate().copy(source = "network-response", playbackSessionId = "playing-video"),
            generation,
        )
        delay(50)
        
        store.activatePlaybackSession("playing-video", System.currentTimeMillis())

        assertEquals(1, store.candidateCount.value)
        assertEquals(
            "playing-video",
            store.visibleSnapshot().single().playbackSessionId,
        )
    }

    private fun createCandidate(
        url: String = "https://example.com/video.mp4",
        kind: MediaKind = MediaKind.DIRECT,
        headers: Map<String, String> = emptyMap(),
        label: String? = null,
        width: Int? = null,
        height: Int? = null
    ): MediaCandidate {
        return MediaCandidate(
            id = UUID.randomUUID().toString(),
            url = url,
            pageUrl = "https://example.com",
            kind = kind,
            headers = headers,
            label = label,
            width = width,
            height = height
        )
    }

    @Test
    fun testSameCandidateNoExtraEmission() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val gen = store.getCurrentSessionGeneration()
        
        val c1 = createCandidate()
        store.recordCandidate(c1, gen)
        delay(50)
        
        assertEquals(1, store.candidateCount.value)
        assertEquals(1, store.countEmissionCount)
        assertEquals(1, store.listEmissionCount)
        
        // Exact duplicate
        val c2 = c1.copy(id = UUID.randomUUID().toString())
        store.recordCandidate(c2, gen)
        delay(50)
        
        assertEquals(1, store.candidateCount.value)
        assertEquals(1, store.countEmissionCount) // No new emission
        assertEquals(1, store.listEmissionCount)  // No new emission
        assertEquals(1, store.duplicateCount)
    }

    @Test
    fun testSameIdentityButNewMetadataProducesMerge() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val gen = store.getCurrentSessionGeneration()
        
        val c1 = createCandidate(headers = mapOf("Ref" to "page1"))
        store.recordCandidate(c1, gen)
        delay(50)
        
        assertEquals(1, store.countEmissionCount)
        assertEquals(1, store.listEmissionCount)
        
        // Same identity, but with new width and merged headers
        val c2 = createCandidate(headers = mapOf("Cookie" to "A=B"), width = 1080)
        store.recordCandidate(c2, gen)
        delay(50)
        
        assertEquals(1, store.candidateCount.value) // Still 1 candidate
        assertEquals(1, store.countEmissionCount)   // Count hasn't changed
        assertEquals(2, store.listEmissionCount)    // List changed!
        
        val merged = store.snapshot().first()
        assertEquals(1080, merged.width)
        assertEquals("page1", merged.headers["Ref"])
        assertEquals("A=B", merged.headers["Cookie"])
    }

    @Test
    fun testDelayedCandidateIgnoredAfterReset() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val oldGen = store.getCurrentSessionGeneration()
        
        store.clear()
        delay(50)
        
        val newGen = store.getCurrentSessionGeneration()
        assertNotEquals(oldGen, newGen)
        
        val delayedC = createCandidate()
        store.recordCandidate(delayedC, oldGen)
        delay(50)
        
        assertEquals(0, store.candidateCount.value)
    }

    @Test
    fun testLimit60Candidates() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val gen = store.getCurrentSessionGeneration()
        
        for (i in 1..65) {
            store.recordCandidate(createCandidate(url = "https://example.com/v$i.mp4"), gen)
        }
        delay(50)
        
        assertEquals(60, store.candidateCount.value)
        assertEquals("https://example.com/v6.mp4", store.snapshot().first().url)
        assertEquals("https://example.com/v65.mp4", store.snapshot().last().url)
    }

    @Test
    fun testSnapshotIsImmutable() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val gen = store.getCurrentSessionGeneration()
        
        store.recordCandidate(createCandidate(), gen)
        delay(50)
        
        val snapshot1 = store.snapshot()
        assertEquals(1, snapshot1.size)
        
        store.recordCandidate(createCandidate(url = "https://example.com/other.mp4"), gen)
        delay(50)
        
        // snapshot1 should still have size 1
        assertEquals(1, snapshot1.size)
        assertEquals(2, store.candidateCount.value)
    }

    @Test
    fun `closed store ignores late renderer callbacks`() = runBlocking {
        val store = CandidateStore()
        val generation = store.getCurrentSessionGeneration()

        store.close()
        store.recordCandidate(createCandidate(), generation)
        delay(50)

        assertEquals(0, store.candidateCount.value)
        assertEquals(emptyList<MediaCandidate>(), store.snapshot())
    }

    @Test
    fun `late 90p evidence invalidates earlier dimensionless candidate`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        val url = "https://cdn.example/clip.mp4"

        store.recordCandidate(createCandidate(url = url), generation)
        delay(50)
        assertEquals(1, store.candidateCount.value)

        store.recordCandidate(
            createCandidate(url = url, width = 640, height = 90),
            generation,
        )
        delay(50)

        assertEquals(0, store.candidateCount.value)
        assertTrue(store.snapshot().isEmpty())
    }

    @Test
    fun `dimensionless source cannot re-add candidate after 90p evidence`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        val url = "https://cdn.example/banner.mp4"

        store.recordCandidate(createCandidate(url = url), generation)
        store.recordCandidate(
            createCandidate(url = url, width = 728, height = 90),
            generation,
        )
        store.recordCandidate(createCandidate(url = url), generation)
        delay(50)

        assertTrue(store.snapshot().isEmpty())
    }

    @Test
    fun `later viable measured playback clears tiny suppression`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        val url = "https://cdn.example/reused.mp4"

        store.recordCandidate(
            createCandidate(url = url, width = 728, height = 90),
            generation,
        )
        store.recordCandidate(
            createCandidate(url = url, width = 1280, height = 720),
            generation,
        )
        delay(50)

        assertEquals(720, store.snapshot().single().height)
    }

    @Test
    fun `tiny quality does not remove a different valid quality`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        val url = "https://cdn.example/video.mp4"

        store.recordCandidate(
            createCandidate(url = url, width = 1280, height = 720),
            generation,
        )
        store.recordCandidate(
            createCandidate(url = url, width = 640, height = 90),
            generation,
        )
        delay(50)

        val candidates = store.snapshot()
        assertEquals(1, candidates.size)
        assertEquals(720, candidates.single().height)
    }

    @Test
    fun `global download falls back to newest populated playback group`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        store.recordCandidate(
            createCandidate(url = "https://cdn.example/old.mp4")
                .copy(playbackSessionId = "old", timestamp = 1L),
            generation,
        )
        store.recordCandidate(
            createCandidate(url = "https://cdn.example/current.mp4")
                .copy(playbackSessionId = "current", timestamp = 2L),
            generation,
        )
        store.activatePlaybackSession("empty-replacement-element", 3L)
        delay(50)

        val snapshot = store.downloadSnapshot("empty-replacement-element")

        assertEquals(listOf("https://cdn.example/current.mp4"), snapshot.map(MediaCandidate::url))
    }

    @Test
    fun `standalone HLS is visible before delayed playback event`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        store.recordCandidate(
            createCandidate(url = "https://cdn.example/master.m3u8")
                .copy(kind = MediaKind.HLS, source = "network-response-passive"),
            generation,
        )
        delay(50)

        assertEquals(1, store.candidateCount.value)
        assertEquals(1, store.downloadSnapshot().size)
    }

    @Test
    fun `root HLS manifest suppresses captured child playlists`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        listOf("master.txt", "sublist_2.txt", "sublist_aud1.txt").forEach { name ->
            store.recordCandidate(
                createCandidate(url = "https://cdn.example/hls/movie/$name")
                    .copy(kind = MediaKind.HLS, source = "network-response-passive"),
                generation,
            )
        }
        delay(50)

        assertEquals(
            listOf("https://cdn.example/hls/movie/master.txt"),
            store.downloadSnapshot().map(MediaCandidate::url),
        )
    }
    @Test
    fun `tiny candidate in one media context does not poison another context`() = runBlocking {
        val store = CandidateStore(scope = CoroutineScope(Dispatchers.Unconfined))
        val generation = store.getCurrentSessionGeneration()
        val url = "https://cdn.example/shared-path.mp4"

        store.recordCandidate(
            createCandidate(url = url, width = 160, height = 90)
                .copy(mediaContextId = "context-A"),
            generation,
        )
        store.recordCandidate(
            createCandidate(url = url, width = null, height = null)
                .copy(mediaContextId = "context-B"),
            generation,
        )
        delay(50)

        val candidates = store.snapshot()
        assertEquals(1, candidates.size)
        assertEquals("context-B", candidates.single().mediaContextId)
    }

}
