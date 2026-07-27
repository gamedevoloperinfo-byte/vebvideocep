package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.DashManifestParser
import com.sirketadi.videocep.browser.MediaCapability
import com.sirketadi.videocep.browser.MediaKind
import com.sirketadi.videocep.browser.MediaVariant
import java.net.URI

data class InstagramAdapterResult(
    val variants: List<MediaVariant>,
    val drmReason: String? = null,
)

class InstagramMediaAdapter {
    fun adapt(result: InstagramMediaResult): InstagramAdapterResult {
        var drmReason: String? = null
        val variants = result.items.flatMap itemLoop@ { item ->
            item.variants.flatMap sourceLoop@ { source ->
                val baseTitle = item.title?.takeIf(String::isNotBlank)
                    ?: "Instagram video ${item.mediaIndex + 1}"
                val sourceName = "instagram-${result.resolverMode.name.lowercase()}"
                val itemPrefix = if (result.items.size > 1) {
                    "Medya ${item.mediaIndex + 1} • "
                } else {
                    ""
                }
                if (source.inlineDashManifest != null) {
                    if (!isSafeInlineDashManifest(source.inlineDashManifest)) {
                        return@sourceLoop emptyList()
                    }
                    val parsed = runCatching {
                        DashManifestParser.parse(
                            manifestUrl = result.canonicalUrl,
                            body = source.inlineDashManifest,
                            headers = source.headers,
                        )
                    }.getOrNull() ?: return@sourceLoop emptyList()
                    if (parsed.protectedContent) {
                        drmReason = parsed.drmReason
                        return@sourceLoop emptyList()
                    }
                    parsed.variants.map { dashVariant ->
                        val qualityKey = listOf(
                            "dash",
                            dashVariant.height,
                            dashVariant.bandwidth,
                        ).joinToString(":")
                        dashVariant.copy(
                            pageUrl = result.canonicalUrl,
                            title = itemPrefix + (
                                dashVariant.height?.let { "${it}p" }
                                    ?: "$baseTitle • ${dashVariant.title}"
                                ),
                            headers = source.headers,
                            source = sourceName,
                            mediaTitle = baseTitle,
                            instagramRecipe = recipe(result, item, qualityKey),
                            capability = dashVariant.capability ?: MediaCapability(
                                mediaKind = MediaKind.DASH,
                                hasVideo = true,
                                hasAudio = true,
                                requiresReferer = true,
                            ),
                        )
                    }
                } else {
                    val url = source.url ?: return@sourceLoop emptyList()
                    listOf(
                        MediaVariant(
                            url = url,
                            pageUrl = result.canonicalUrl,
                            audioUrl = source.audioUrl,
                            audioHeaders = source.audioHeaders,
                            title = itemPrefix + (
                                source.height?.let { "${it}p" }
                                    ?: "$baseTitle • ${source.label}"
                                ),
                            kind = source.kind,
                            headers = source.headers,
                            width = source.width,
                            height = source.height,
                            bandwidth = source.bandwidth,
                            mimeType = source.mimeType,
                            source = sourceName,
                            mediaTitle = baseTitle,
                            instagramRecipe = recipe(result, item, source.qualityKey),
                            capability = MediaCapability(
                                mediaKind = source.kind,
                                hasVideo = true,
                                hasAudio = true,
                                requiresMerge = source.audioUrl != null,
                                requiresReferer = true,
                                requiresCookie = source.headers.keys.any {
                                    it.equals("Cookie", ignoreCase = true)
                                },
                            ),
                        ),
                    )
                }
            }
        }
        return InstagramAdapterResult(
            variants = variants.distinctBy { variant ->
                listOf(
                    variant.instagramRecipe?.mediaIndex,
                    variant.instagramRecipe?.selectedQualityKey,
                    variant.url,
                    variant.audioUrl,
                )
            },
            drmReason = drmReason,
        )
    }

    private fun isSafeInlineDashManifest(manifest: String): Boolean {
        if (manifest.length > MAX_INLINE_DASH_CHARS) return false
        val lowered = manifest.lowercase()
        if (
            "<!doctype" in lowered ||
            "<!entity" in lowered ||
            "file:" in lowered ||
            "content:" in lowered ||
            "javascript:" in lowered
        ) return false

        val absoluteUrls = ABSOLUTE_URL.findAll(manifest)
            .take(MAX_INLINE_DASH_URLS + 1)
            .map { it.value.replace("&amp;", "&") }
            .toList()
        if (absoluteUrls.size > MAX_INLINE_DASH_URLS) return false
        return absoluteUrls.all { url ->
            val host = runCatching { URI(url).host.orEmpty().lowercase() }.getOrDefault("")
            host == "instagram.com" || host.endsWith(".instagram.com") ||
                host == "cdninstagram.com" || host.endsWith(".cdninstagram.com") ||
                host == "fbcdn.net" || host.endsWith(".fbcdn.net")
        }
    }

    private fun recipe(
        result: InstagramMediaResult,
        item: InstagramMediaItem,
        qualityKey: String,
    ) = InstagramResolutionRecipe(
        canonicalPostUrl = result.canonicalUrl,
        mediaId = item.mediaId ?: result.mediaId,
        mediaIndex = item.mediaIndex,
        selectedQualityKey = qualityKey,
        resolverMode = result.resolverMode,
        createdAt = System.currentTimeMillis(),
    )

    private companion object {
        const val MAX_INLINE_DASH_CHARS = 2_000_000
        const val MAX_INLINE_DASH_URLS = 2_000
        val ABSOLUTE_URL = Regex("""https://[^\s<"']+""", RegexOption.IGNORE_CASE)
    }

}
