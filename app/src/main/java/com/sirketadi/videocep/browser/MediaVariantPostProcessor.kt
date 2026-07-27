package com.sirketadi.videocep.browser

internal object MediaVariantPostProcessor {
    fun combineSeparateTracks(variants: List<MediaVariant>): List<MediaVariant> {
        val result = mutableListOf<MediaVariant>()
        val contextGroups = variants.groupBy(::contextGroupKey)

        contextGroups.values.forEach { group ->
            result.addAll(mergeVariants(group))
        }

        return result
            .distinctBy {
                listOf(
                    it.url,
                    it.audioUrl,
                    it.height,
                    it.bandwidth,
                    it.playbackSessionId,
                    it.mediaContextId,
                    it.platformMediaId,
                    it.postId,
                    it.requestGroupId,
                )
            }
            .sortedWith(
                compareByDescending<MediaVariant> { it.height ?: 0 }
                    .thenByDescending { it.bandwidth ?: 0L },
            )
    }


    /**
     * Strong Facebook identities must dominate transient request groups. Audio
     * and video tracks belonging to the same post may be fetched by different
     * requests, so including requestGroupId when a context/platform id exists
     * would prevent a valid merge. The request group is only a fallback when
     * no stronger media identity is available.
     */
    private fun contextGroupKey(variant: MediaVariant): String = when {
        !variant.mediaContextId.isNullOrBlank() ->
            "context:${variant.mediaContextId}"
        !variant.platformMediaId.isNullOrBlank() ->
            "platform:${variant.platformMediaId}"
        !variant.postId.isNullOrBlank() ->
            "post:${variant.postId}"
        !variant.requestGroupId.isNullOrBlank() ->
            "request:${variant.requestGroupId}"
        !variant.playbackSessionId.isNullOrBlank() ->
            "playback:${variant.playbackSessionId}"
        else -> "page:${variant.pageUrl.ifEmpty { "unknown" }}"
    }

    private fun mergeVariants(sessionVariants: List<MediaVariant>): List<MediaVariant> {
        val result = mutableListOf<MediaVariant>()
        val audioVariants = sessionVariants.filter(::isAudioOnly)
            .sortedByDescending { it.bandwidth ?: 0L }
        val videoVariants = sessionVariants.filter(::isVideoOnly)
            .sortedWith(
                compareByDescending<MediaVariant> { it.height ?: 0 }
                    .thenByDescending { it.bandwidth ?: 0L },
            )
        val standalone = sessionVariants.filterNot {
            it in audioVariants || it in videoVariants
        }

        if (audioVariants.isEmpty() || videoVariants.isEmpty()) {
            result.addAll(sessionVariants)
        } else {
            val audio = audioVariants.first()
            result.addAll(videoVariants.map { video ->
                createMergedVariant(video, audio)
            })
            result.addAll(standalone)
        }
        return result
    }

    private fun createMergedVariant(video: MediaVariant, audio: MediaVariant): MediaVariant {
        return video.copy(
            audioUrl = audio.url,
            audioHeaders = audio.headers,
            title = video.title + " (Birleşik)",
            kind = MediaKind.MERGE_REQUIRED,
            capability = MediaCapability(
                mediaKind = MediaKind.MERGE_REQUIRED,
                hasVideo = true,
                hasAudio = true,
                requiresMerge = true,
                requiresCookie = video.headers.containsHeader("Cookie") ||
                    audio.headers.containsHeader("Cookie"),
                requiresReferer = video.headers.containsHeader("Referer") ||
                    audio.headers.containsHeader("Referer"),
                requiresOrigin = video.headers.containsHeader("Origin") ||
                    audio.headers.containsHeader("Origin"),
            ),
        )
    }



    private fun isAudioOnly(variant: MediaVariant): Boolean =
        variant.mimeType?.startsWith("audio/", ignoreCase = true) == true ||
            variant.capability?.let { it.hasAudio && !it.hasVideo } == true

    private fun isVideoOnly(variant: MediaVariant): Boolean =
        variant.mimeType?.startsWith("video/", ignoreCase = true) == true ||
            variant.capability?.let { it.hasVideo && !it.hasAudio } == true

    private fun Map<String, String>.containsHeader(name: String): Boolean =
        keys.any { it.equals(name, ignoreCase = true) }
}
