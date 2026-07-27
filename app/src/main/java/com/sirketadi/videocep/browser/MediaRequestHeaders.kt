package com.sirketadi.videocep.browser

import java.net.URI

object MediaRequestHeaders {
    fun build(
        captured: Map<String, String>,
        mediaUrl: String,
        pageUrl: String,
        userAgent: String,
        cookieProvider: (String) -> String?,
    ): Map<String, String> {
        val headers = captured
            .filter { (name, value) -> name.isNotBlank() && value.isNotBlank() }
            .toMutableMap()

        replaceIfPresent(headers, "User-Agent", userAgent)
        
        var targetCookie = runCatching { cookieProvider(mediaUrl) }.getOrNull().orEmpty()
        if (targetCookie.isBlank() && isSameSite(pageUrl, mediaUrl)) {
            targetCookie = runCatching { cookieProvider(pageUrl) }.getOrNull().orEmpty()
        }
        if (targetCookie.isNotBlank()) replaceHeader(headers, "Cookie", targetCookie)

        if (!headers.containsHeader("Referer")) {
            val referer = if (isCrossOrigin(pageUrl, mediaUrl)) {
                // Match modern browser referrer policy: do not forward path/query tokens
                // to a different origin. Sites that require an exact Referer can still
                // provide one through the captured request headers.
                originOf(pageUrl)?.plus("/")
            } else {
                sanitizedReferer(pageUrl)
            }
            referer?.let { headers["Referer"] = it }
        }
        if (!headers.containsHeader("Origin") && isCrossOrigin(pageUrl, mediaUrl)) {
            originOf(pageUrl)?.let { headers["Origin"] = it }
        }
        return headers
    }

    fun refreshTargetCookie(
        headers: Map<String, String>,
        mediaUrl: String,
        sourcePageUrl: String?,
        cookieProvider: (String) -> String?,
    ): Map<String, String> = headers.toMutableMap().apply {
        refreshTargetCookie(this, mediaUrl, sourcePageUrl, cookieProvider)
    }

    fun forDownload(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { it.lowercase() !in TRANSIENT_REQUEST_HEADERS }

    private fun refreshTargetCookie(
        headers: MutableMap<String, String>,
        mediaUrl: String,
        sourcePageUrl: String?,
        cookieProvider: (String) -> String?,
    ) {
        val referer = headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
        val targetCookie = runCatching { cookieProvider(mediaUrl) }.getOrNull().orEmpty()
        if (targetCookie.isNotBlank()) {
            replaceHeader(headers, "Cookie", targetCookie)
            return
        }

        if (headers.containsHeader("Cookie")) return

        val sameOriginFallback = listOfNotNull(referer, sourcePageUrl)
            .distinct()
            .firstOrNull { isSameSite(it, mediaUrl) }
            ?.let { runCatching { cookieProvider(it) }.getOrNull().orEmpty() }
            .orEmpty()
        if (sameOriginFallback.isNotBlank()) {
            replaceHeader(headers, "Cookie", sameOriginFallback)
        }
    }

    private fun replaceIfPresent(headers: MutableMap<String, String>, name: String, value: String) {
        if (value.isNotBlank()) replaceHeader(headers, name, value)
    }

    private fun replaceHeader(headers: MutableMap<String, String>, name: String, value: String) {
        headers.keys.filter { it.equals(name, ignoreCase = true) }.forEach(headers::remove)
        headers[name] = value
    }

    private fun Map<String, String>.containsHeader(name: String) =
        keys.any { it.equals(name, ignoreCase = true) }

    private fun isCrossOrigin(pageUrl: String, mediaUrl: String): Boolean {
        val pageOrigin = originOf(pageUrl) ?: return false
        val mediaOrigin = originOf(mediaUrl) ?: return false
        return !pageOrigin.equals(mediaOrigin, ignoreCase = true)
    }

    private fun isSameSite(firstUrl: String, secondUrl: String): Boolean {
        val firstHost = runCatching { URI(firstUrl).host?.trimEnd('.')?.lowercase() }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
            ?: return false
        val secondHost = runCatching { URI(secondUrl).host?.trimEnd('.')?.lowercase() }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
            ?: return false

        // A registrable-domain approximation based on the last two labels is unsafe
        // for public suffixes such as co.uk: a.co.uk and b.co.uk are unrelated sites.
        // Without a public-suffix database, only exact hosts and real parent/subdomain
        // relationships are accepted for cookie fallback.
        return firstHost == secondHost ||
            firstHost.endsWith(".$secondHost") ||
            secondHost.endsWith(".$firstHost")
    }

    internal fun originOf(url: String): String? = runCatching {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase()?.takeIf { it == "http" || it == "https" }
            ?: return@runCatching null
        val host = uri.host?.lowercase()?.takeIf(String::isNotBlank) ?: return@runCatching null
        val defaultPort = if (scheme == "https") 443 else 80
        scheme + "://" + host + if (uri.port >= 0 && uri.port != defaultPort) ":${uri.port}" else ""
    }.getOrNull()

    private fun sanitizedReferer(url: String): String? = runCatching {
        val uri = URI(url)
        val origin = originOf(url) ?: return@runCatching null
        val path = uri.rawPath?.takeIf(String::isNotEmpty) ?: "/"
        origin + path + uri.rawQuery?.let { "?$it" }.orEmpty()
    }.getOrNull()

    private val TRANSIENT_REQUEST_HEADERS = setOf(
        "accept-encoding",
        "connection",
        "content-length",
        "host",
        "if-range",
        "range",
    )
}
