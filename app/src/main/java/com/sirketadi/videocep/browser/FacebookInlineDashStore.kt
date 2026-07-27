package com.sirketadi.videocep.browser

import java.util.concurrent.ConcurrentHashMap

class FacebookInlineDashStore(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val entries = ConcurrentHashMap<String, FacebookInlineDashPayload>()

    fun put(payload: FacebookInlineDashPayload) {
        val key = payload.mediaContextId
            ?: payload.platformMediaId
            ?: payload.postId
            ?: return
        entries[key] = payload
        prune()
    }

    fun snapshotForContext(
        mediaContextId: String,
        platformMediaId: String?,
        postId: String?,
    ): List<FacebookInlineDashPayload> {
        prune()
        return entries.values.filter { payload ->
            when {
                payload.mediaContextId != null -> payload.mediaContextId == mediaContextId
                platformMediaId != null && payload.platformMediaId != null ->
                    payload.platformMediaId == platformMediaId
                postId != null && payload.postId != null -> payload.postId == postId
                else -> false
            }
        }
    }

    fun clear() = entries.clear()

    private fun prune() {
        val oldest = clock() - INLINE_DASH_TTL_MS
        entries.entries.removeIf { it.value.reportedAt < oldest }
    }

    private companion object {
        const val INLINE_DASH_TTL_MS = 120_000L
    }
}
