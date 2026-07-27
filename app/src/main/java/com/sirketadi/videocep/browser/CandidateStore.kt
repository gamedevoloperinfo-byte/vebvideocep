package com.sirketadi.videocep.browser

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CandidateStore(
    val sessionId: String = "",
    scope: CoroutineScope? = null,
) {
    private val ownedScope = scope == null
    private val processingScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var closed = false
    private val _candidates = ArrayList<MediaCandidate>()
    private val tinyCandidateIdentities = HashSet<String>()
    
    private val _candidateCount = MutableStateFlow(0)
    val candidateCount: StateFlow<Int> = _candidateCount.asStateFlow()
    
    private val _candidatesFlow = MutableStateFlow<List<MediaCandidate>>(emptyList())
    val candidatesFlow: StateFlow<List<MediaCandidate>> = _candidatesFlow.asStateFlow()

    private val _acceptedCandidates = MutableSharedFlow<MediaCandidate>(
        extraBufferCapacity = MAX_PENDING_CANDIDATES,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val acceptedCandidates: SharedFlow<MediaCandidate> = _acceptedCandidates
    
    private val mutex = Mutex()
    @Volatile private var currentSessionGeneration: Long = 0
    @Volatile private var activePlaybackSessionId: String? = null
    @Volatile private var activePlaybackTimestamp: Long = 0L
    
    var callbackCount = 0L
        private set
    var acceptedCount = 0L
        private set
    var duplicateCount = 0L
        private set
    var countEmissionCount = 0L
        private set
    var listEmissionCount = 0L
        private set

    private val channel = Channel<Pair<MediaCandidate, Long>>(
        capacity = MAX_PENDING_CANDIDATES,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    init {
        processingScope.launch {
            for ((candidate, generation) in channel) {
                processCandidate(candidate, generation)
            }
        }
    }

    fun getCurrentSessionGeneration(): Long = currentSessionGeneration

    suspend fun clear() {
        mutex.withLock {
            currentSessionGeneration++
            activePlaybackSessionId = null
            activePlaybackTimestamp = 0L
            _candidates.clear()
            tinyCandidateIdentities.clear()
            
            if (_candidateCount.value != 0) {
                _candidateCount.value = 0
                countEmissionCount++
            }
            if (_candidatesFlow.value.isNotEmpty()) {
                _candidatesFlow.value = emptyList()
                listEmissionCount++
            }
            DebugLogger.log(
                "CANDIDATE_STORE_CLEARED",
                "Store cleared. New generation: $currentSessionGeneration"
            )
        }
    }

    suspend fun snapshot(playbackSessionId: String? = null): List<MediaCandidate> {
        mutex.withLock {
            return if (playbackSessionId == null) {
                _candidates.toList()
            } else {
                _candidates.filter { it.playbackSessionId == playbackSessionId }
            }
        }
    }

    suspend fun visibleSnapshot(): List<MediaCandidate> {
        mutex.withLock {
            val activeId = activePlaybackSessionId
            return if (activeId == null) {
                _candidates.filter(::isStandaloneVisible)
            } else {
                _candidates.filter { it.playbackSessionId == activeId }
            }
        }
    }

    /**
     * Returns one coherent playback group for the global FAB. Some players
     * replace their video element while loading, so the last JS playback id
     * can be newer than the network candidates. Falling back to the newest
     * populated group keeps the FAB useful without mixing unrelated videos.
     */
    suspend fun downloadSnapshot(preferredPlaybackSessionId: String? = null): List<MediaCandidate> {
        mutex.withLock {
            preferredPlaybackSessionId?.let { preferred ->
                _candidates.filter { it.playbackSessionId == preferred }
                    .takeIf(List<MediaCandidate>::isNotEmpty)
                    ?.let { return preferRootManifest(it) }
            }
            activePlaybackSessionId?.let { active ->
                _candidates.filter { it.playbackSessionId == active }
                    .takeIf(List<MediaCandidate>::isNotEmpty)
                    ?.let { return preferRootManifest(it) }
            }
            val newestPopulatedSession = _candidates.asReversed()
                .firstNotNullOfOrNull(MediaCandidate::playbackSessionId)
            if (newestPopulatedSession != null) {
                return preferRootManifest(_candidates.filter {
                    it.playbackSessionId == newestPopulatedSession
                })
            }
            return preferRootManifest(_candidates.filter(::isStandaloneVisible))
        }
    }

    @Deprecated("Use snapshotForFacebookRequest for strict context isolation")
    suspend fun snapshotForContext(
        mediaContextId: String,
        platformMediaId: String? = null,
        permalink: String? = null,
    ): List<MediaCandidate> = snapshotForFacebookRequest(
        FacebookFabRequest(
            contextId = mediaContextId,
            playbackSessionId = null,
            domVideoId = null,
            platformMediaId = platformMediaId,
            postId = null,
            permalink = permalink,
            sourceFingerprint = null,
            containerFingerprint = null,
            requestGroupId = null,
            elementGeneration = null,
            pageUrl = null,
            clickedAt = System.currentTimeMillis(),
        ),
    )

    suspend fun snapshotForFacebookRequest(
        request: FacebookFabRequest,
    ): List<MediaCandidate> = mutex.withLock {
        _candidates
            .asSequence()
            .filter { matchesFacebookRequest(it, request) }
            .sortedWith(
                compareByDescending<MediaCandidate> {
                    facebookMatchScore(it, request)
                }.thenByDescending(MediaCandidate::timestamp),
            )
            .toList()
    }

    suspend fun activatePlaybackSession(playbackSessionId: String, eventTime: Long) {
        mutex.withLock {
            activePlaybackSessionId = playbackSessionId
            activePlaybackTimestamp = eventTime
            emitVisibleCountLocked()
            DebugLogger.log(
                "CANDIDATE_ACTIVE_PLAYBACK_CHANGED",
                "sessionId=$sessionId | playbackSessionId=$playbackSessionId | retained=${_candidates.size}",
            )
        }
    }

    fun recordCandidate(candidate: MediaCandidate, generation: Long) {
        if (!closed) channel.trySend(candidate to generation)
    }

    fun close() {
        if (closed) return
        closed = true
        channel.close()
        if (ownedScope) processingScope.cancel()
    }

    private suspend fun processCandidate(candidate: MediaCandidate, generation: Long) {
        mutex.withLock {
            callbackCount++
            
            if (generation != currentSessionGeneration) {
                return // Old generation, ignore
            }
            
            val effectiveCandidate = candidate
                .copy(url = MediaUrlNormalizer.normalize(candidate.url))

            if (!MediaCandidateFilter.shouldAccept(effectiveCandidate.url, effectiveCandidate.kind)) {
                return
            }

            val candidateIdentity = buildString {
                append(
                    effectiveCandidate.mediaContextId
                        ?: effectiveCandidate.platformMediaId
                        ?: effectiveCandidate.postId
                        ?: effectiveCandidate.playbackSessionId
                        ?: "unassigned"
                )
                append('|')
                append(MediaCandidateFilter.identityKey(effectiveCandidate.url))
            }
            val hasMeasuredResolution =
                effectiveCandidate.width != null || effectiveCandidate.height != null
            if (
                candidateIdentity in tinyCandidateIdentities &&
                !hasMeasuredResolution
            ) {
                DebugLogger.log(
                    "CANDIDATE_REJECTED_PREVIOUSLY_TINY",
                    "sessionId: $sessionId | url: ${candidate.url.hashCode()}",
                )
                return
            }

            val index = _candidates.indexOfFirst { existing ->
                contextsCompatible(existing, effectiveCandidate) &&
                    MediaCandidateFilter.isSameVariant(existing, effectiveCandidate)
            }

            if (!MediaCandidateFilter.hasViableResolution(effectiveCandidate)) {
                tinyCandidateIdentities.add(candidateIdentity)
                if (index >= 0) {
                    _candidates.removeAt(index)
                    emitVisibleCountLocked()
                    _candidatesFlow.value = _candidates.toList()
                    listEmissionCount++
                    DebugLogger.log(
                        "CANDIDATE_INVALIDATED_TINY",
                        "sessionId: $sessionId | url: ${candidate.url.hashCode()} | width: ${candidate.width} | height: ${candidate.height}",
                    )
                }
                DebugLogger.log("CANDIDATE_REJECTED_TINY", "sessionId: $sessionId | url: ${candidate.url.hashCode()} | width: ${candidate.width} | height: ${candidate.height}")
                return
            }
            if (hasMeasuredResolution) {
                tinyCandidateIdentities.remove(candidateIdentity)
            }
            
            if (index >= 0) {
                val existing = _candidates[index]
                
                // Merge meaningful properties
                val mergedHeaders = existing.headers + effectiveCandidate.headers
                val mergedLabel = effectiveCandidate.label?.takeIf { it.isNotBlank() } ?: existing.label
                val mergedWidth = effectiveCandidate.width ?: existing.width
                val mergedHeight = effectiveCandidate.height ?: existing.height
                val mergedMimeType = effectiveCandidate.mimeType ?: existing.mimeType
                val mergedPlaybackSessionId =
                    effectiveCandidate.playbackSessionId ?: existing.playbackSessionId
                val mergedSource = effectiveCandidate.source ?: existing.source
                
                val mergedMediaContextId = effectiveCandidate.mediaContextId ?: existing.mediaContextId
                val mergedPlatformMediaId = effectiveCandidate.platformMediaId ?: existing.platformMediaId
                val mergedDomVideoId = effectiveCandidate.domVideoId ?: existing.domVideoId
                val mergedPostId = effectiveCandidate.postId ?: existing.postId
                val mergedPermalink = effectiveCandidate.permalink ?: existing.permalink
                val mergedRequestGroupId = effectiveCandidate.requestGroupId ?: existing.requestGroupId
                
                val isExactlySame = existing.headers == mergedHeaders &&
                        existing.label == mergedLabel &&
                        existing.width == mergedWidth &&
                        existing.height == mergedHeight &&
                        existing.mimeType == mergedMimeType &&
                        existing.playbackSessionId == mergedPlaybackSessionId &&
                        existing.source == mergedSource &&
                        existing.mediaContextId == mergedMediaContextId &&
                        existing.platformMediaId == mergedPlatformMediaId &&
                        existing.domVideoId == mergedDomVideoId &&
                        existing.postId == mergedPostId &&
                        existing.permalink == mergedPermalink &&
                        existing.requestGroupId == mergedRequestGroupId

                if (!isExactlySame) {
                    val merged = existing.copy(
                        headers = mergedHeaders,
                        label = mergedLabel,
                        width = mergedWidth,
                        height = mergedHeight,
                        mimeType = mergedMimeType,
                        playbackSessionId = mergedPlaybackSessionId,
                        source = mergedSource,
                        mediaContextId = mergedMediaContextId,
                        platformMediaId = mergedPlatformMediaId,
                        domVideoId = mergedDomVideoId,
                        postId = mergedPostId,
                        permalink = mergedPermalink,
                        requestGroupId = mergedRequestGroupId
                    )
                    _candidates[index] = merged
                    
                    _candidatesFlow.value = _candidates.toList()
                    emitVisibleCountLocked()
                    listEmissionCount++
                    acceptedCount++
                    _acceptedCandidates.tryEmit(merged)
                    DebugLogger.log("CANDIDATE_ACCEPTED_FOR_SESSION", "sessionId: $sessionId | candidateId: ${candidate.url.hashCode()} | resultingCount: ${_candidates.size}")
                } else {
                    duplicateCount++
                }
            } else {
                if (_candidates.size >= 60) {
                    _candidates.removeAt(0)
                }
                _candidates.add(effectiveCandidate)
                
                val currentSize = _candidates.size
                emitVisibleCountLocked()
                
                _candidatesFlow.value = _candidates.toList()
                listEmissionCount++
                acceptedCount++
                _acceptedCandidates.tryEmit(effectiveCandidate)
                DebugLogger.log("CANDIDATE_ACCEPTED_FOR_SESSION", "sessionId: $sessionId | candidateId: ${candidate.url.hashCode()} | resultingCount: $currentSize")
            }
        }
    }

    private fun matchesFacebookRequest(
        candidate: MediaCandidate,
        request: FacebookFabRequest,
    ): Boolean {
        candidate.mediaContextId?.let { return it == request.contextId }

        if (request.platformMediaId != null && candidate.platformMediaId != null) {
            return candidate.platformMediaId == request.platformMediaId
        }
        if (request.postId != null && candidate.postId != null) {
            return candidate.postId == request.postId
        }
        if (request.requestGroupId != null && candidate.requestGroupId != null) {
            return candidate.requestGroupId == request.requestGroupId
        }
        if (request.permalink != null && candidate.permalink != null) {
            return normalizePermalink(candidate.permalink) ==
                normalizePermalink(request.permalink)
        }
        return false
    }

    private fun facebookMatchScore(
        candidate: MediaCandidate,
        request: FacebookFabRequest,
    ): Int = when {
        candidate.mediaContextId == request.contextId -> 1_000
        request.platformMediaId != null &&
            candidate.platformMediaId == request.platformMediaId -> 800
        request.postId != null && candidate.postId == request.postId -> 700
        request.requestGroupId != null &&
            candidate.requestGroupId == request.requestGroupId -> 600
        request.permalink != null && candidate.permalink != null &&
            normalizePermalink(candidate.permalink) ==
                normalizePermalink(request.permalink) -> 500
        else -> 0
    }

    private fun contextsCompatible(
        first: MediaCandidate,
        second: MediaCandidate,
    ): Boolean {
        if (first.mediaContextId != null || second.mediaContextId != null) {
            return first.mediaContextId != null &&
                second.mediaContextId != null &&
                first.mediaContextId == second.mediaContextId
        }
        if (first.platformMediaId != null || second.platformMediaId != null) {
            return first.platformMediaId != null &&
                second.platformMediaId != null &&
                first.platformMediaId == second.platformMediaId
        }
        if (first.postId != null || second.postId != null) {
            return first.postId != null &&
                second.postId != null &&
                first.postId == second.postId
        }
        if (first.requestGroupId != null || second.requestGroupId != null) {
            return first.requestGroupId != null &&
                second.requestGroupId != null &&
                first.requestGroupId == second.requestGroupId
        }
        return first.playbackSessionId == second.playbackSessionId
    }

    private fun normalizePermalink(value: String): String = runCatching {
        val uri = java.net.URI(value)
        buildString {
            append(uri.scheme?.lowercase().orEmpty())
            append("://")
            append(uri.host?.lowercase().orEmpty())
            append(uri.path.orEmpty().trimEnd('/'))
            val stableQuery = uri.rawQuery.orEmpty()
                .split('&')
                .filter { part ->
                    val key = part.substringBefore('=').lowercase()
                    key in setOf("v", "story_fbid", "fbid")
                }
                .sorted()
                .joinToString("&")
            if (stableQuery.isNotBlank()) append('?').append(stableQuery)
        }
    }.getOrDefault(value.substringBefore('#').substringBefore('?').trimEnd('/'))

    private fun emitVisibleCountLocked() {
        val activeId = activePlaybackSessionId
        val visibleCount = if (activeId == null) {
            _candidates.count(::isStandaloneVisible)
        } else {
            _candidates.count { it.playbackSessionId == activeId }
        }
        if (_candidateCount.value != visibleCount) {
            _candidateCount.value = visibleCount
            countEmissionCount++
        }
    }

    companion object {
        private const val MAX_PENDING_CANDIDATES = 256
        fun isStandaloneVisible(candidate: MediaCandidate): Boolean =
            candidate.playbackSessionId != null ||
                candidate.kind == MediaKind.HLS ||
                candidate.kind == MediaKind.DASH ||
                candidate.source?.startsWith("network-response", ignoreCase = true) != true

        private fun preferRootManifest(candidates: List<MediaCandidate>): List<MediaCandidate> {
            val roots = candidates.filter { candidate ->
                if (candidate.kind != MediaKind.HLS && candidate.kind != MediaKind.DASH) {
                    return@filter false
                }
                val fileName = runCatching {
                    java.net.URI(candidate.url).path.orEmpty()
                        .substringAfterLast('/')
                        .lowercase()
                }.getOrDefault("")
                fileName.startsWith("master") || fileName.startsWith("manifest")
            }
            return roots.ifEmpty { candidates }
        }
    }
}
