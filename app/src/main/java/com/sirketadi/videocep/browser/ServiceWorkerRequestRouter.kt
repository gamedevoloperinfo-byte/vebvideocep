package com.sirketadi.videocep.browser

import java.net.URI

internal object ServiceWorkerRequestRouter {
    fun selectSessionId(
        requestUrl: String,
        referer: String?,
        pageUrls: Map<String, String>,
        activeSessions: Set<String>,
    ): String? {
        if (pageUrls.isEmpty()) return null

        val normalizedReferer = pageIdentity(referer)
        if (normalizedReferer.isNotBlank()) {
            val exactReferer = pageUrls
                .filterValues { pageIdentity(it) == normalizedReferer }
                .keys
            if (exactReferer.size == 1) return exactReferer.single()
            val exactActive = exactReferer.intersect(activeSessions)
            if (exactActive.size == 1) return exactActive.single()
        }

        val routingHost = host(referer).ifBlank { host(requestUrl) }
        if (routingHost.isNotBlank()) {
            val matched = pageUrls
                .filterValues { host(it) == routingHost }
                .keys
            if (matched.size == 1) return matched.single()
            val matchedActive = matched.intersect(activeSessions)
            if (matchedActive.size == 1) return matchedActive.single()
        }

        return pageUrls.keys.singleOrNull()
    }

    @Deprecated("Use selectSessionId; service-worker requests must not be broadcast")
    fun selectSessionIds(
        requestUrl: String,
        referer: String?,
        pageUrls: Map<String, String>,
        activeSessions: Set<String>,
    ): Set<String> = selectSessionId(
        requestUrl = requestUrl,
        referer = referer,
        pageUrls = pageUrls,
        activeSessions = activeSessions,
    )?.let(::setOf).orEmpty()

    private fun pageIdentity(url: String?): String = try {
        val uri = URI(url.orEmpty())
        val stableQuery = uri.rawQuery.orEmpty()
            .split('&')
            .filter { part ->
                part.substringBefore('=').lowercase() in
                    setOf("v", "story_fbid", "fbid")
            }
            .sorted()
            .joinToString("&")
        buildString {
            append(uri.host.orEmpty().lowercase())
            append(uri.path.orEmpty().trimEnd('/'))
            if (stableQuery.isNotBlank()) append('?').append(stableQuery)
        }
    } catch (_: IllegalArgumentException) {
        ""
    }

    private fun host(url: String?): String = try {
        URI(url.orEmpty()).host.orEmpty().lowercase()
    } catch (_: IllegalArgumentException) {
        ""
    }
}
