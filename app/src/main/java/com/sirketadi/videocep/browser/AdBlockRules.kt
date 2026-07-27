package com.sirketadi.videocep.browser

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.URI

object AdBlockRules {
    private val blockedHostFragments = setOf(
        "2mdn.net",
        "adform.net",
        "adnxs.com",
        "adsrvr.org",
        "doubleclick.net",
        "criteo.com",
        "criteo.net",
        "exoclick.com",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "google-analytics.com",
        "googletagmanager.com",
        "hilltopads.net",
        "onclicka.com",
        "popads.net",
        "propellerads.com",
        "pubmatic.com",
        "rubiconproject.com",
        "scorecardresearch.com",
        "taboola.com",
        "trafficjunky.net",
        "wargamings.net",
        "outbrain.com",
    )

    fun shouldBlock(url: String): Boolean {
        val host = NetworkPerfTracker.measureUriParse {
            runCatching { URI(url).host.orEmpty().lowercase() }.getOrDefault("")
        }
        if (isBlockedHost(host)) return true
        // Player bootstrap, manifests, signed media and authentication/token
        // traffic remain fail-open unless the host itself is a known ad host.
        if (isCriticalPlaybackResource(url)) return false
        return RemoteCaptureRules.shouldReject(url)
    }

    fun isBlockedHost(host: String): Boolean =
        blockedHostFragments.any { host == it || host.endsWith(".$it") }

    internal fun isCriticalPlaybackResource(url: String): Boolean {
        val normalized = url.substringBefore('#').lowercase()
        val path = normalized.substringBefore('?')
        if (path.endsWith(".m3u8") || path.endsWith(".mpd") ||
            path.endsWith(".mp4") || path.endsWith(".m4s") ||
            path.endsWith(".ts") || path.endsWith(".key")
        ) return true
        return listOf(
            "/manifest", "/master", "/playlist", "/player",
            "/embed", "/token", "/authorize", "/auth/",
            "/graphql", "playback", "videoplayback",
        ).any(normalized::contains)
    }

    fun emptyResponse(url: String? = null): WebResourceResponse {
        var mime = "text/plain"
        var data = ByteArray(0)
        
        if (url != null) {
            val extension = url.substringBefore('?').substringAfterLast('.', "").lowercase()
            when (extension) {
                "js" -> mime = "application/javascript"
                "css" -> mime = "text/css"
                "png", "jpg", "jpeg", "gif", "webp", "svg" -> {
                    mime = "image/png"
                    // 1x1 transparent PNG
                    data = byteArrayOf(
                        -119, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82, 
                        0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0, 31, 21, -60, -119, 
                        0, 0, 0, 10, 73, 68, 65, 84, 120, -38, 99, 96, 0, 0, 0, 2, 0, 1, 
                        -27, 39, -34, -4, 0, 0, 0, 0, 73, 69, 78, 68, -82, 66, 96, -126
                    )
                }
            }
        }
        
        return WebResourceResponse(
            mime,
            "utf-8",
            200,
            "OK",
            null,
            ByteArrayInputStream(data),
        )
    }
}
