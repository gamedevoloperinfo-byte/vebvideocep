package com.sirketadi.videocep.browser.instagram

import org.json.JSONObject

enum class InstagramResolverMode {
    PUBLIC,
    AUTHENTICATED,
}

data class InstagramResolutionRecipe(
    val canonicalPostUrl: String,
    val mediaId: String?,
    val mediaIndex: Int,
    val selectedQualityKey: String?,
    val resolverMode: InstagramResolverMode,
    val createdAt: Long,
) {
    fun toJson(): String = JSONObject()
        .put("canonicalPostUrl", canonicalPostUrl)
        .put("mediaId", mediaId)
        .put("mediaIndex", mediaIndex)
        .put("selectedQualityKey", selectedQualityKey)
        .put("resolverMode", resolverMode.name)
        .put("createdAt", createdAt)
        .toString()

    fun sameDownloadIdentity(other: InstagramResolutionRecipe): Boolean =
        canonicalPostUrl == other.canonicalPostUrl &&
            mediaIndex == other.mediaIndex &&
            selectedQualityKey == other.selectedQualityKey

    companion object {
        fun fromJson(value: String?): InstagramResolutionRecipe? {
            if (value.isNullOrBlank() || value.length > MAX_RECIPE_JSON_LENGTH) return null
            return runCatching {
                val json = JSONObject(value)
                val canonical = json.optString("canonicalPostUrl").trim()
                require(InstagramRequestContext.isInstagramPageHost(canonical))
                val normalized = parseCanonicalInstagramUrl(canonical)
                    ?: error("Unsupported Instagram recipe URL")
                InstagramResolutionRecipe(
                    canonicalPostUrl = normalized.canonicalUrl,
                    mediaId = json.optString("mediaId").takeIf(String::isNotBlank),
                    mediaIndex = json.optInt("mediaIndex", 0).coerceIn(0, MAX_MEDIA_INDEX),
                    selectedQualityKey = json.optString("selectedQualityKey")
                        .takeIf(String::isNotBlank)
                        ?.take(MAX_QUALITY_KEY_LENGTH),
                    resolverMode = runCatching {
                        InstagramResolverMode.valueOf(json.optString("resolverMode"))
                    }.getOrDefault(InstagramResolverMode.PUBLIC),
                    createdAt = json.optLong("createdAt", 0L).coerceAtLeast(0L),
                )
            }.getOrNull()
        }

        private const val MAX_RECIPE_JSON_LENGTH = 8_192
        private const val MAX_MEDIA_INDEX = 100
        private const val MAX_QUALITY_KEY_LENGTH = 256
    }
}
