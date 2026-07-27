package com.sirketadi.videocep.browser.instagram

data class InstagramMediaItem(
    val mediaIndex: Int,
    val mediaId: String?,
    val title: String?,
    val thumbnailUrl: String?,
    val durationMs: Long?,
    val variants: List<InstagramMediaVariant>,
)

data class InstagramMediaResult(
    val canonicalUrl: String,
    val mediaId: String?,
    val title: String?,
    val thumbnailUrl: String? = null,
    val items: List<InstagramMediaItem>,
    val resolverMode: InstagramResolverMode,
) {
    val variantCount: Int get() = items.sumOf { it.variants.size }
}
