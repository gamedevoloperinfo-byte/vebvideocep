package com.sirketadi.videocep.browser

import java.net.URI

object MediaCandidateFilter {
    private val blockedTokens = setOf(
        "ad", "ads", "advert", "advertisement", "analytics", "banner", "beacon",
        "midroll", "pixel", "postroll", "preroll", "promo", "tracking", "vast", "vpaid",
    )
    private val blockedNames = setOf("blank.mp4", "empty.mp4", "pixel.mp4")
    private val identityQueryKeys = setOf(
        "bitrate", "height", "id", "q", "quality", "res", "resolution", "width",
    )

    /** Minimum intrinsic resolution for a candidate to be considered real content. */
    private const val MIN_CONTENT_HEIGHT = 120
    private const val MIN_CONTENT_WIDTH = 200

    fun shouldAccept(url: String, kind: MediaKind): Boolean {
        if (kind == MediaKind.BLOB) return false
        if (RemoteCaptureRules.shouldReject(url)) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return false
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank() || AdBlockRules.isBlockedHost(host)) return false

        val path = uri.path.orEmpty().lowercase()
        val extension = path.substringAfterLast('.', "")
        if (extension == "webmanifest") return false
        if ("/uploads/malker/" in path) return false
        if (extension in MediaClassifier.segmentExtensions) return false
        val fileName = path.substringAfterLast('/')
        if (fileName in blockedNames) return false
        if (extension == "mp4" && isStreamingInitializationSegment(path, fileName)) return false

        val queryKeys = uri.rawQuery.orEmpty()
            .split('&')
            .map { it.substringBefore('=').lowercase() }
        val tokens = (path.split(Regex("[^a-z0-9]+")) + queryKeys)
            .filter(String::isNotBlank)
            .toSet()
        return tokens.none(blockedTokens::contains)
    }

    fun shouldAcceptPassiveResponse(url: String, pageUrl: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty().lowercase()
        val pageHost = runCatching { URI(pageUrl).host.orEmpty().lowercase() }.getOrDefault("")
        if (host.endsWith("vimeocdn.com")) {
            if ("/portrait/" in path || "/custom_asset/" in path) return false
            val embeddedSize = VIMEO_IMAGE_SIZE.find(path)
            if (embeddedSize != null) {
                val width = embeddedSize.groupValues[1].toIntOrNull()
                val height = embeddedSize.groupValues[2].toIntOrNull()
                if (width != null && height != null &&
                    (width < MIN_CONTENT_WIDTH || height < MIN_CONTENT_HEIGHT)
                ) {
                    return false
                }
            }
        }
        if (pageHost.endsWith("vimeo.com") && host.endsWith("bynder.com")) return false
        return true
    }

    /**
     * Returns true if the candidate has a viable resolution for real content.
     * Candidates with unknown dimensions (null) always pass — their resolution
     * will be determined later during manifest parsing or network resolution.
     */
    fun hasViableResolution(candidate: MediaCandidate): Boolean {
        val h = candidate.height
        val w = candidate.width
        
        // A known height is the strongest evidence. Wide 90p banner videos must
        // not pass merely because their width exceeds the minimum.
        if (h != null) return h >= MIN_CONTENT_HEIGHT
        if (w != null) return w >= MIN_CONTENT_WIDTH
        return true
    }

    /**
     * Returns true if a resolved variant has a viable resolution for real content.
     * Variants with unknown height always pass.
     */
    fun isViableVariant(height: Int?): Boolean {
        return height == null || height >= MIN_CONTENT_HEIGHT
    }

    fun identityKey(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url.substringBefore('#')
        val authority = buildString {
            append(uri.host?.lowercase().orEmpty())
            if (uri.port >= 0) append(':').append(uri.port)
        }
        val identityQuery = uri.rawQuery.orEmpty()
            .split('&')
            .mapNotNull { parameter ->
                val key = parameter.substringBefore('=').lowercase()
                parameter.takeIf { key in identityQueryKeys }
            }
            .sorted()
            .joinToString("&")
        return buildString {
            append(uri.scheme?.lowercase()).append("://").append(authority)
            append(uri.rawPath.orEmpty())
            if (identityQuery.isNotEmpty()) append('?').append(identityQuery)
        }
    }

    fun isSameVariant(first: MediaCandidate, second: MediaCandidate): Boolean {
        if (identityKey(first.url) != identityKey(second.url)) return false
        val playbackSessionMatches =
            first.playbackSessionId == null ||
                second.playbackSessionId == null ||
                first.playbackSessionId == second.playbackSessionId
        val heightMatches = first.height == null || second.height == null || first.height == second.height
        val widthMatches = first.width == null || second.width == null || first.width == second.width
        return playbackSessionMatches && heightMatches && widthMatches
    }

    private fun isStreamingInitializationSegment(path: String, fileName: String): Boolean =
        fileName.startsWith("init") || STREAM_INITIALIZATION_PATH.containsMatchIn(path)

    private val STREAM_INITIALIZATION_PATH =
        Regex("/(?:vid|aud)/(?:avc1|hvc1|hev1|mp4a)/0/0/")
    private val VIMEO_IMAGE_SIZE = Regex("""[_/-]([0-9]{2,4})x([0-9]{2,4})(?:[_./-]|$)""")
}
