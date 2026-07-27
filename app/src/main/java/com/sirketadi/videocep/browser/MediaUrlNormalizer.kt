package com.sirketadi.videocep.browser

import java.net.URI

internal object MediaUrlNormalizer {
    fun normalize(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val host = uri.host?.lowercase().orEmpty()
        if (!host.endsWith("cdninstagram.com") || uri.rawQuery.isNullOrBlank()) return url
        val cleanQuery = uri.rawQuery.split('&')
            .filterNot {
                it.substringBefore('=').lowercase() in INSTAGRAM_RANGE_PARAMETERS
            }
            .joinToString("&")
        return buildString {
            append(uri.scheme).append("://").append(uri.rawAuthority)
            append(uri.rawPath.orEmpty())
            if (cleanQuery.isNotEmpty()) append('?').append(cleanQuery)
            uri.rawFragment?.let { append('#').append(it) }
        }
    }

    private val INSTAGRAM_RANGE_PARAMETERS = setOf("bytestart", "byteend", "range")
}
