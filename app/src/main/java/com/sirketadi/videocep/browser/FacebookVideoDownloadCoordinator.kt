package com.sirketadi.videocep.browser

class FacebookVideoDownloadCoordinator(
    private val candidateStore: CandidateStore,
    private val inlineDashStore: FacebookInlineDashStore,
    private val resolver: UniversalMediaResolver,
) {
    sealed interface Result {
        data class Resolved(
            val variants: List<MediaVariant>,
            val message: String?,
        ) : Result

        data object NoCandidateYet : Result
        data class Failed(val safeMessage: String) : Result
    }

    suspend fun resolve(
        request: FacebookFabRequest,
        capturedSubtitles: List<MediaSubtitle>,
        userAgent: String,
        currentMediaTitle: String?,
        cookieProvider: (String) -> String?,
    ): Result {
        val candidates = candidateStore.snapshotForFacebookRequest(request)
        val inlineDash = inlineDashStore.snapshotForContext(
            mediaContextId = request.contextId,
            platformMediaId = request.platformMediaId,
            postId = request.postId,
        )
        if (candidates.isEmpty() && inlineDash.isEmpty()) return Result.NoCandidateYet

        return runCatching {
            val resolved = resolver.resolve(
                candidates = candidates,
                inlineDashManifests = inlineDash,
                capturedSubtitles = capturedSubtitles,
                userAgent = userAgent,
                currentMediaTitle = currentMediaTitle,
                cookieProvider = cookieProvider,
            )
            val contextVariants = resolved.variants.map { variant ->
                variant.copy(
                    mediaContextId = variant.mediaContextId ?: request.contextId,
                    platformMediaId = variant.platformMediaId ?: request.platformMediaId,
                    postId = variant.postId ?: request.postId,
                    requestGroupId = variant.requestGroupId ?: request.requestGroupId,
                    playbackSessionId =
                        variant.playbackSessionId ?: request.playbackSessionId,
                )
            }
            Result.Resolved(contextVariants, resolved.message)
        }.getOrElse {
            DebugLogger.log(
                "FACEBOOK_CONTEXT_RESOLVE_FAILED",
                "type=${it.javaClass.simpleName}",
            )
            Result.Failed("Facebook video kaynakları çözümlenemedi")
        }
    }
}
