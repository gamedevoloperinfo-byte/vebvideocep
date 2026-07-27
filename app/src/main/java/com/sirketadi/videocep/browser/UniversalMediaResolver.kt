package com.sirketadi.videocep.browser

open class UniversalMediaResolver(
    private val networkResolver: NetworkMediaResolver,
) {
    data class Result(
        val variants: List<MediaVariant>,
        val message: String?,
    )

    open suspend fun resolve(
        candidates: List<MediaCandidate>,
        inlineDashManifests: List<FacebookInlineDashPayload> = emptyList(),
        capturedSubtitles: List<MediaSubtitle>,
        userAgent: String,
        currentMediaTitle: String?,
        cookieProvider: (String) -> String?,
    ): Result {
        var resolverMessage: String? = null
        val networkVariants = candidates.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<MediaCandidate>> {
                    candidatePriority(it.value)
                }.thenByDescending { it.index },
            )
            .take(MAX_RESOLVE_CANDIDATES)
            .map { it.value }
            .flatMap { candidate ->
                val contextualHeaders = MediaRequestHeaders.build(
                    captured = candidate.headers,
                    mediaUrl = candidate.url,
                    pageUrl = candidate.pageUrl,
                    userAgent = userAgent,
                    cookieProvider = cookieProvider,
                )
                when (
                    val result = networkResolver.resolve(
                        candidate.copy(headers = contextualHeaders),
                    )
                ) {
                    is ResolveResult.Resolved -> result.variants.map { variant ->
                        variant.copy(
                            pageUrl = variant.pageUrl.ifBlank { candidate.pageUrl },
                            source = variant.source ?: candidate.source,
                            mediaTitle = variant.mediaTitle ?: currentMediaTitle,
                            playbackSessionId =
                                variant.playbackSessionId ?: candidate.playbackSessionId,
                            mediaContextId = candidate.mediaContextId,
                            platformMediaId = candidate.platformMediaId,
                            postId = candidate.postId,
                            requestGroupId = candidate.requestGroupId,
                            subtitles = (variant.subtitles + capturedSubtitles)
                                .distinctBy(MediaSubtitle::stableId),
                        )
                    }
                    is ResolveResult.ProtectedContent -> {
                        resolverMessage = result.drmReason ?: "DRM korumalı içerik"
                        emptyList()
                    }
                    is ResolveResult.Failed -> {
                        resolverMessage = result.message
                        emptyList()
                    }
                    is ResolveResult.Unsupported -> {
                        resolverMessage = result.reason
                        emptyList()
                    }
                }
            }

        val inlineVariants = inlineDashManifests.flatMap { payload ->
            val contextualHeaders = MediaRequestHeaders.build(
                captured = emptyMap(),
                mediaUrl = payload.pageUrl,
                pageUrl = payload.pageUrl,
                userAgent = userAgent,
                // The inline MPD belongs to the Facebook page, but its BaseURL
                // entries normally point at fbcdn.net. A browser would not send a
                // facebook.com Cookie header to that CDN, so do not seed the
                // generated variant headers with the page cookie. Signed CDN URLs,
                // Referer and User-Agent remain available.
                cookieProvider = { null },
            )
            val parsed = runCatching {
                DashManifestParser.parse(
                    manifestUrl = payload.pageUrl,
                    body = payload.manifest,
                    headers = contextualHeaders,
                )
            }.getOrElse { error ->
                DebugLogger.log(
                    "FACEBOOK_INLINE_DASH_PARSE_FAILED",
                    "type=${error.javaClass.simpleName}",
                )
                resolverMessage = "Facebook DASH manifesti çözümlenemedi"
                return@flatMap emptyList()
            }
            if (parsed.protectedContent) {
                resolverMessage = parsed.drmReason ?: "DRM korumalı içerik"
                emptyList()
            } else {
                parsed.variants.map { variant ->
                    variant.copy(
                        pageUrl = payload.pageUrl,
                        source = "facebook-inline-dash",
                        mediaTitle = currentMediaTitle,
                        mediaContextId = payload.mediaContextId,
                        platformMediaId = payload.platformMediaId,
                        postId = payload.postId,
                        requestGroupId = payload.requestGroupId,
                        subtitles = (variant.subtitles + capturedSubtitles)
                            .distinctBy(MediaSubtitle::stableId),
                    )
                }
            }
        }

        val resolved = (networkVariants + inlineVariants)
            .distinctBy(MediaVariant::stableId)
        val variants = MediaVariantPostProcessor.combineSeparateTracks(
            preferExplicitQualities(resolved),
        )
        // A rejected advertisement or stale preload must not surface as an
        // error when another candidate resolved successfully.
        return Result(
            variants = variants,
            message = resolverMessage.takeIf { variants.isEmpty() },
        )
    }

    private fun candidatePriority(candidate: MediaCandidate): Int = when {
        candidate.kind == MediaKind.HLS || candidate.kind == MediaKind.DASH -> 300
        candidate.height != null || candidate.width != null -> 200
        candidate.observedInWebView -> 100
        else -> 0
    }

    private companion object {
        const val MAX_RESOLVE_CANDIDATES = 20
    }
}
