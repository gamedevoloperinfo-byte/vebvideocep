package com.sirketadi.videocep.browser

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

class FacebookRequestContextRegistry(
    private val browserSessionId: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val byMediaUrl = ConcurrentHashMap<String, FacebookNetworkContext>()
    private val byRequestGroup = ConcurrentHashMap<String, FacebookNetworkContext>()
    private val targetedCapture = AtomicReference<FacebookTargetedCapture?>(null)

    fun registerCandidate(candidate: MediaCandidate) {
        val context = candidate.toNetworkContext() ?: return
        candidate.requestGroupId?.let { byRequestGroup[it] = context }
        if (candidate.url.startsWith("http", ignoreCase = true)) {
            byMediaUrl[MediaRequestFingerprint.of(candidate.url)] = context
        }
        prune()
    }

    fun registerContext(
        mediaUrl: String?,
        mediaContextId: String?,
        platformMediaId: String?,
        postId: String?,
        permalink: String?,
        requestGroupId: String?,
        ttlMs: Long = REQUEST_GROUP_TTL_MS,
    ) {
        if (
            mediaContextId.isNullOrBlank() &&
            platformMediaId.isNullOrBlank() &&
            postId.isNullOrBlank() &&
            requestGroupId.isNullOrBlank()
        ) return
        val now = clock()
        val context = FacebookNetworkContext(
            browserSessionId = browserSessionId,
            mediaContextId = mediaContextId,
            platformMediaId = platformMediaId,
            postId = postId,
            permalink = permalink,
            requestGroupId = requestGroupId,
            mediaUrlIdentity = mediaUrl?.takeIf { it.startsWith("http", true) }
                ?.let(MediaRequestFingerprint::of),
            createdAt = now,
            expiresAt = now + ttlMs,
        )
        requestGroupId?.takeIf(String::isNotBlank)?.let { byRequestGroup[it] = context }
        context.mediaUrlIdentity?.let { byMediaUrl[it] = context.copy(expiresAt = now + MEDIA_URL_TTL_MS) }
        prune()
    }

    fun resolve(
        requestUrl: String,
        requestGroupId: String? = null,
        referer: String? = null,
    ): FacebookNetworkContext? {
        prune()
        requestGroupId
            ?.let(byRequestGroup::get)
            ?.takeIf(::isValid)
            ?.let { return it }

        if (requestUrl.startsWith("http", ignoreCase = true)) {
            byMediaUrl[MediaRequestFingerprint.of(requestUrl)]
                ?.takeIf(::isValid)
                ?.let { return it }
        }

        targetedCapture.get()
            ?.takeIf { it.expiresAt >= clock() && isFacebookMediaRequest(requestUrl) }
            ?.let { capture ->
                return FacebookNetworkContext(
                    browserSessionId = capture.browserSessionId,
                    mediaContextId = capture.mediaContextId,
                    platformMediaId = capture.platformMediaId,
                    postId = capture.postId,
                    permalink = capture.permalink,
                    requestGroupId = capture.requestGroupId,
                    mediaUrlIdentity = null,
                    createdAt = capture.startedAt,
                    expiresAt = capture.expiresAt,
                )
            }

        val refererIdentity = referer
            ?.takeIf { it.startsWith("http", true) }
            ?.let(MediaRequestFingerprint::of)
        if (refererIdentity != null) {
            byMediaUrl[refererIdentity]
                ?.takeIf(::isValid)
                ?.let { return it }
        }
        return null
    }

    fun startTargetedCapture(capture: FacebookTargetedCapture) {
        require(capture.browserSessionId == browserSessionId)
        targetedCapture.set(capture)
    }

    fun clearTargetedCapture(contextId: String) {
        targetedCapture.get()
            ?.takeIf { it.mediaContextId == contextId }
            ?.let { targetedCapture.compareAndSet(it, null) }
    }

    fun clear() {
        byMediaUrl.clear()
        byRequestGroup.clear()
        targetedCapture.set(null)
    }

    internal fun activeEntryCount(): Int {
        prune()
        return byMediaUrl.size + byRequestGroup.size + if (targetedCapture.get() != null) 1 else 0
    }

    private fun MediaCandidate.toNetworkContext(): FacebookNetworkContext? {
        if (
            mediaContextId.isNullOrBlank() &&
            platformMediaId.isNullOrBlank() &&
            postId.isNullOrBlank() &&
            requestGroupId.isNullOrBlank()
        ) return null
        val now = clock()
        return FacebookNetworkContext(
            browserSessionId = browserSessionId,
            mediaContextId = mediaContextId,
            platformMediaId = platformMediaId,
            postId = postId,
            permalink = permalink,
            requestGroupId = requestGroupId,
            mediaUrlIdentity = url.takeIf { it.startsWith("http", true) }
                ?.let(MediaRequestFingerprint::of),
            createdAt = now,
            expiresAt = now + MEDIA_URL_TTL_MS,
        )
    }

    private fun prune() {
        val now = clock()
        byMediaUrl.entries.removeIf { it.value.expiresAt < now }
        byRequestGroup.entries.removeIf { it.value.expiresAt < now }
        targetedCapture.get()
            ?.takeIf { it.expiresAt < now }
            ?.let { targetedCapture.compareAndSet(it, null) }
    }


    private fun isFacebookMediaRequest(url: String): Boolean = runCatching {
        val uri = java.net.URI(url)
        val host = uri.host.orEmpty().lowercase()
        val path = uri.path.orEmpty().lowercase()
        host.endsWith("fbcdn.net") ||
            host.endsWith("facebook.com") && (
                path.endsWith(".mp4") ||
                    path.endsWith(".m3u8") ||
                    path.endsWith(".mpd") ||
                    path.contains("/video/")
                )
    }.getOrDefault(false)

    private fun isValid(context: FacebookNetworkContext): Boolean =
        context.browserSessionId == browserSessionId && context.expiresAt >= clock()

    private companion object {
        const val MEDIA_URL_TTL_MS = 120_000L
        const val REQUEST_GROUP_TTL_MS = 20_000L
    }
}
