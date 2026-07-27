package com.sirketadi.videocep.browser

import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps short-lived request headers in memory and reuses them only inside the
 * exact site family that observed them. Facebook and Instagram are deliberately
 * separate even though both may use fbcdn.net media hosts.
 */
class SiteRequestContextStore(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class StoredHeader(
        val originalName: String,
        val value: String,
        val observedAt: Long,
    )

    private val valuesByFamily =
        ConcurrentHashMap<String, ConcurrentHashMap<String, StoredHeader>>()

    fun observe(pageUrl: String, requestUrl: String, headers: Map<String, String>) {
        val family = familyForPage(pageUrl) ?: familyForRequest(requestUrl) ?: return
        val now = clock()
        val familyValues = valuesByFamily.getOrPut(family) { ConcurrentHashMap() }
        headers.forEach { (name, value) ->
            val normalizedName = name.trim().lowercase()
            if (value.isNotBlank() && normalizedName in TOKEN_HEADER_NAMES) {
                familyValues[normalizedName] = StoredHeader(name.trim(), value, now)
            }
        }
        prune(family, DEFAULT_CONTEXT_TTL_MS)
    }

    fun enrich(
        pageUrl: String,
        mediaUrl: String,
        captured: Map<String, String>,
    ): Map<String, String> {
        val family = familyForPage(pageUrl) ?: return captured
        val reusable = reusableHeadersForTarget(
            family = family,
            targetUrl = mediaUrl,
            pageHeaders = snapshot(pageUrl),
        )
        return mergeCaseInsensitive(reusable, captured)
    }

    /** Returns only unexpired headers for the page's exact site family. */
    fun snapshot(
        pageUrl: String,
        maxAgeMs: Long = DEFAULT_CONTEXT_TTL_MS,
    ): Map<String, String> {
        val family = familyForPage(pageUrl) ?: return emptyMap()
        prune(family, maxAgeMs)
        return valuesByFamily[family]
            .orEmpty()
            .values
            .associate { it.originalName to it.value }
    }

    fun clearFor(pageUrl: String) {
        familyForPage(pageUrl)?.let(valuesByFamily::remove)
    }

    fun getPlatformMediaId(pageUrl: String, mediaUrl: String): String? =
        extractPlatformMediaId(pageUrl, mediaUrl)

    fun clear() {
        valuesByFamily.clear()
    }

    private fun prune(family: String, maxAgeMs: Long) {
        val cutoff = clock() - maxAgeMs.coerceAtLeast(0L)
        valuesByFamily[family]?.entries?.removeIf { it.value.observedAt < cutoff }
        if (valuesByFamily[family]?.isEmpty() == true) valuesByFamily.remove(family)
    }

    private fun familyForPage(url: String): String? {
        val host = hostOf(url)
        return when {
            host.matchesAny("instagram.com", "instagr.am") -> FAMILY_INSTAGRAM
            host.matchesAny("facebook.com") -> FAMILY_FACEBOOK
            host.matchesAny("x.com", "twitter.com") -> FAMILY_X
            host.matchesAny("fc2.com", "fc2video.com") -> FAMILY_FC2
            else -> null
        }
    }

    private fun familyForRequest(url: String): String? {
        val host = hostOf(url)
        return when {
            host.matchesAny("instagram.com", "cdninstagram.com") -> FAMILY_INSTAGRAM
            host.matchesAny("facebook.com", "fbsbx.com") -> FAMILY_FACEBOOK
            host.matchesAny("x.com", "twitter.com", "twimg.com") -> FAMILY_X
            host.matchesAny("fc2.com", "fc2video.com") -> FAMILY_FC2
            else -> null
        }
    }

    /**
     * Replays authentication-style headers only to first-party page/API hosts.
     * Media CDN requests already carry the headers captured from that exact
     * request; injecting CSRF/app/authorization headers into fbcdn, twimg or
     * cdninstagram would cross an origin boundary and is intentionally refused.
     */
    private fun reusableHeadersForTarget(
        family: String,
        targetUrl: String,
        pageHeaders: Map<String, String>,
    ): Map<String, String> {
        val host = hostOf(targetUrl)
        val firstPartyTarget = when (family) {
            FAMILY_INSTAGRAM -> host.matchesAny("instagram.com", "instagr.am")
            FAMILY_FACEBOOK -> host.matchesAny("facebook.com")
            FAMILY_X -> host.matchesAny("x.com", "twitter.com", "twimg.com")
            FAMILY_FC2 -> host.matchesAny("fc2.com", "fc2video.com")
            else -> false
        }
        return if (firstPartyTarget) pageHeaders else emptyMap()
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty().lowercase() }.getOrDefault("")

    private fun String.matchesAny(vararg domains: String): Boolean =
        domains.any { this == it || endsWith(".$it") }

    private fun mergeCaseInsensitive(
        older: Map<String, String>,
        newer: Map<String, String>,
    ): Map<String, String> = LinkedHashMap<String, String>().apply {
        putAll(older)
        newer.forEach { (name, value) ->
            keys.filter { it.equals(name, ignoreCase = true) }.forEach(::remove)
            put(name, value)
        }
    }

    private fun extractPlatformMediaId(pageUrl: String, requestUrl: String): String? {
        val fbVideoId = Regex("[?&]v=([0-9]+)").find(requestUrl)?.groupValues?.get(1)
            ?: Regex("[?&]v=([0-9]+)").find(pageUrl)?.groupValues?.get(1)
            ?: Regex("/videos?/([0-9]+)").find(requestUrl)?.groupValues?.get(1)
            ?: Regex("/videos?/([0-9]+)").find(pageUrl)?.groupValues?.get(1)
            ?: Regex("/reel/([0-9]+)").find(requestUrl)?.groupValues?.get(1)
            ?: Regex("/reel/([0-9]+)").find(pageUrl)?.groupValues?.get(1)
        if (fbVideoId != null) return fbVideoId

        val graphqlMatch = Regex("%22video_id%22%3A%22([0-9]+)%22").find(requestUrl)
            ?: Regex("\"video_id\":\"([0-9]+)\"").find(requestUrl)
            ?: Regex("%22target_id%22%3A%22([0-9]+)%22").find(requestUrl)
        return graphqlMatch?.groupValues?.get(1)
    }

    companion object {
        const val DEFAULT_CONTEXT_TTL_MS = 5 * 60 * 1_000L

        private const val FAMILY_INSTAGRAM = "instagram"
        private const val FAMILY_FACEBOOK = "facebook"
        private const val FAMILY_X = "x"
        private const val FAMILY_FC2 = "fc2"

        private val TOKEN_HEADER_NAMES = setOf(
            "authorization",
            "x-asbd-id",
            "x-ig-app-id",
            "x-csrftoken",
            "x-csrf-token",
            "x-guest-token",
            "x-fc2-video-access-token",
        )
    }
}
