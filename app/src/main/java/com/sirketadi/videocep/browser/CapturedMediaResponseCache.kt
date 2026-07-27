package com.sirketadi.videocep.browser

import java.util.LinkedHashMap

/**
 * Keeps only small manifest responses that were already fetched successfully by
 * the passive WebView probe. Signed/one-shot media URLs can expire before the
 * user opens the quality sheet, so resolving from the observed response is both
 * faster and more reliable than issuing the same request a second time.
 */
internal object CapturedMediaResponseCache {
    data class Entry(
        val resolvedUrl: String,
        val contentType: String?,
        val body: ByteArray,
        val capturedAt: Long,
    )

    private val entries = object : LinkedHashMap<String, Entry>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun put(
        requestUrl: String,
        resolvedUrl: String,
        contentType: String?,
        body: ByteArray,
        now: Long = System.currentTimeMillis(),
    ) {
        if (body.isEmpty() || body.size > MAX_BODY_BYTES) return
        val entry = Entry(resolvedUrl, contentType, body.copyOf(), now)
        entries[requestUrl] = entry
        entries[resolvedUrl] = entry
    }

    @Synchronized
    fun get(url: String, now: Long = System.currentTimeMillis()): Entry? {
        prune(now)
        return entries[url]?.let { entry ->
            entry.copy(body = entry.body.copyOf())
        }
    }

    @Synchronized
    internal fun clear() {
        entries.clear()
    }

    private fun prune(now: Long) {
        entries.entries.removeIf { now - it.value.capturedAt > TTL_MS }
    }

    internal const val MAX_BODY_BYTES = 2 * 1024 * 1024
    private const val MAX_ENTRIES = 96
    private const val TTL_MS = 2 * 60 * 1000L
}
