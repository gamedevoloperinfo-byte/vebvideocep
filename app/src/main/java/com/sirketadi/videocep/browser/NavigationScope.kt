package com.sirketadi.videocep.browser

import java.net.URI

internal object NavigationScope {
    fun shouldReset(previousUrl: String, nextUrl: String): Boolean {
        if (previousUrl.isBlank()) return true
        val previous = key(previousUrl) ?: return true
        val next = key(nextUrl) ?: return true
        return previous != next
    }

    private fun key(url: String): PageKey? = runCatching {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase()?.takeIf { it == "http" || it == "https" }
            ?: return@runCatching null
        val host = uri.host?.lowercase()?.takeIf(String::isNotBlank)
            ?: return@runCatching null
        val defaultPort = if (scheme == "https") 443 else 80
        PageKey(
            scheme = scheme,
            host = host,
            port = uri.port.takeIf { it >= 0 } ?: defaultPort,
            path = uri.path.orEmpty().ifBlank { "/" }.trimEnd('/').ifBlank { "/" },
        )
    }.getOrNull()

    private data class PageKey(
        val scheme: String,
        val host: String,
        val port: Int,
        val path: String,
    )
}
