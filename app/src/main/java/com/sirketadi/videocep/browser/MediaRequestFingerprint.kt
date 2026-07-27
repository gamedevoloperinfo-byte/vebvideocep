package com.sirketadi.videocep.browser

import java.net.URI

object MediaRequestFingerprint {
    fun of(url: String): String {
        val normalized = MediaUrlNormalizer.normalize(url)
        return runCatching {
            val uri = URI(normalized)
            val host = uri.host.orEmpty().lowercase()
            val path = uri.path.orEmpty()
            val stableQuery = uri.rawQuery.orEmpty()
                .split('&')
                .filter(String::isNotBlank)
                .filterNot { part ->
                    val key = part.substringBefore('=').lowercase()
                    key in VOLATILE_QUERY_KEYS || key.startsWith("__")
                }
                .sorted()
                .joinToString("&")
            buildString {
                append(host)
                append(path)
                if (stableQuery.isNotBlank()) {
                    append('?')
                    append(stableQuery)
                }
            }
        }.getOrDefault(normalized.substringBefore('#'))
    }

    private val VOLATILE_QUERY_KEYS = setOf(
        "token", "sig", "signature", "expires", "exp", "oh", "oe",
        "bytestart", "byteend", "range", "rn", "rbuf", "efg",
    )
}
