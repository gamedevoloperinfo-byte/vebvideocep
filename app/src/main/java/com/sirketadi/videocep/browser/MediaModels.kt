package com.sirketadi.videocep.browser

import com.sirketadi.videocep.browser.instagram.InstagramResolutionRecipe
import java.util.UUID

enum class MediaKind {
    DIRECT,
    HLS,
    DASH,
    MERGE_REQUIRED,
    BLOB,
    UNKNOWN,
}

data class MediaCandidate(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val pageUrl: String,
    val kind: MediaKind,
    val headers: Map<String, String> = emptyMap(),
    val label: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val mimeType: String? = null,
    val source: String? = null,
    val observedInWebView: Boolean = false,
    val playbackSessionId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val mediaContextId: String? = null,
    val platformMediaId: String? = null,
    val domVideoId: String? = null,
    val postId: String? = null,
    val permalink: String? = null,
    val requestGroupId: String? = null,
)

data class MediaSubtitle(
    val url: String,
    val label: String,
    val language: String? = null,
    val mimeType: String = "text/vtt",
    val headers: Map<String, String> = emptyMap(),
    val isDefault: Boolean = false,
) {
    val stableId: String = listOf(url, language, label).joinToString("|")
}

enum class DrmType {
    NONE,
    WIDEVINE,
    PLAYREADY,
    SAMPLE_AES,
    UNKNOWN
}

data class MediaCapability(
    val mediaKind: MediaKind,
    val hasVideo: Boolean = true,
    val hasAudio: Boolean = true,
    val hasSubtitles: Boolean = false,
    val requiresMerge: Boolean = false,
    val isLive: Boolean = false,
    val isEncrypted: Boolean = false,
    val drmDetected: Boolean = false,
    val drmType: DrmType = DrmType.NONE,
    val drmReason: String? = null,
    val requiresCookie: Boolean = false,
    val requiresReferer: Boolean = false,
    val requiresOrigin: Boolean = false,
    val estimatedSizeKnown: Boolean = false,
    val resumable: Boolean = false,
)

data class MediaVariant(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val pageUrl: String = "",
    val audioUrl: String? = null,
    val audioHeaders: Map<String, String> = emptyMap(),
    val title: String,
    val kind: MediaKind,
    val timestamp: Long = System.currentTimeMillis(),
    val headers: Map<String, String>,
    val width: Int? = null,
    val height: Int? = null,
    val bandwidth: Long? = null,
    val mimeType: String? = null,
    val source: String? = null,
    val mediaTitle: String? = null,
    val subtitles: List<MediaSubtitle> = emptyList(),
    val selectedSubtitle: MediaSubtitle? = null,
    val playbackSessionId: String? = null,
    val mediaContextId: String? = null,
    val platformMediaId: String? = null,
    val postId: String? = null,
    val requestGroupId: String? = null,
    val instagramRecipe: InstagramResolutionRecipe? = null,
    val capability: MediaCapability? = null,
) {
    val stableId: String = listOf(
        mediaContextId,
        platformMediaId,
        postId,
        requestGroupId,
        instagramRecipe?.mediaIndex,
        instagramRecipe?.selectedQualityKey,
        url,
        height,
        bandwidth,
        playbackSessionId,
    ).joinToString("|")
}

sealed interface ResolveResult {
    data class Resolved(val variants: List<MediaVariant>) : ResolveResult
    data class ProtectedContent(val drmType: DrmType = DrmType.UNKNOWN, val drmReason: String? = null) : ResolveResult
    data class Unsupported(val reason: String) : ResolveResult
    data class Failed(val message: String) : ResolveResult
}

data class ActiveVideoSession(
    val playbackSessionId: String,
    val videoId: String?,
    val visible: Boolean,
    val event: String,
    val time: Long,
)

internal fun preferExplicitQualities(variants: List<MediaVariant>): List<MediaVariant> {
    val hasExplicitHlsQuality = variants.any {
        it.kind == MediaKind.HLS && (it.height != null || it.bandwidth != null)
    }
    if (!hasExplicitHlsQuality) return variants
    return variants.filterNot {
        it.kind == MediaKind.HLS && it.height == null && it.bandwidth == null
    }
}
