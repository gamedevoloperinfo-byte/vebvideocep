package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.MediaVariant
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface InstagramCoordinatorResult {
    data class Success(
        val media: InstagramMediaResult,
        val variants: List<MediaVariant>,
    ) : InstagramCoordinatorResult
    data class Failure(val error: InstagramError) : InstagramCoordinatorResult
}

class InstagramDownloadCoordinator(
    private val normalizer: InstagramUrlNormalizer,
    private val publicResolver: InstagramPublicResolver,
    private val authenticatedResolver: InstagramAuthenticatedResolver,
    private val sessionProvider: InstagramSessionProvider,
    private val adapter: InstagramMediaAdapter,
) {
    private val operationGeneration = AtomicLong(0L)
    private val mutableState = MutableStateFlow<InstagramDownloadState>(InstagramDownloadState.Idle)
    val state: StateFlow<InstagramDownloadState> = mutableState.asStateFlow()

    suspend fun resolve(input: String): InstagramCoordinatorResult {
        val operation = operationGeneration.incrementAndGet()
        updateState(operation, InstagramDownloadState.ValidatingUrl)
        val normalized = normalizer.normalize(input).getOrElse { cause ->
            val error = when (cause) {
                is InstagramUrlNormalizer.UnsupportedInstagramUrl,
                is InstagramUrlNormalizer.UnsafeInstagramRedirect,
                is InstagramUrlNormalizer.TooManyInstagramRedirects -> InstagramError.UnsupportedUrl
                is IOException -> InstagramError.NetworkUnavailable
                else -> InstagramError.InvalidUrl
            }
            updateState(operation, InstagramDownloadState.Error(error))
            return InstagramCoordinatorResult.Failure(error)
        }

        updateState(operation, InstagramDownloadState.ResolvingPublic)
        return when (val public = publicResolver.resolve(normalized)) {
            is InstagramResolutionAttempt.Success -> finish(public.result, operation)
            is InstagramResolutionAttempt.NeedsSession -> {
                resolveWithSessionOrPrompt(normalized, public.error, operation)
            }
            is InstagramResolutionAttempt.Failure -> {
                val authenticated = sessionProvider.currentContext(normalized.canonicalUrl).authenticated
                val sessionMayHelp = public.error == InstagramError.NoMediaFound ||
                    public.error == InstagramError.ParserChanged
                if ((authenticated || sessionMayHelp) &&
                    public.error != InstagramError.RateLimited &&
                    public.error != InstagramError.ContentNotFound &&
                    public.error != InstagramError.RegionRestricted &&
                    public.error != InstagramError.NetworkUnavailable
                ) {
                    resolveWithSessionOrPrompt(normalized, public.error, operation)
                } else {
                    updateState(operation, InstagramDownloadState.Error(public.error))
                    InstagramCoordinatorResult.Failure(public.error)
                }
            }
        }
    }

    suspend fun refresh(recipe: InstagramResolutionRecipe): InstagramCoordinatorResult {
        val result = resolve(recipe.canonicalPostUrl)
        if (result !is InstagramCoordinatorResult.Success) return result
        val matched = selectRecipeVariant(result.variants, recipe)
        return if (matched != null) {
            InstagramCoordinatorResult.Success(result.media, listOf(matched))
        } else {
            val error = InstagramError.NoMediaFound
            mutableState.value = InstagramDownloadState.Error(error)
            InstagramCoordinatorResult.Failure(error)
        }
    }

    /** Invalidates any resolver operation that is still completing in the background. */
    fun reset() {
        operationGeneration.incrementAndGet()
        mutableState.value = InstagramDownloadState.Idle
    }

    fun markEnqueuing(itemCount: Int = 1) {
        mutableState.value = InstagramDownloadState.Enqueuing(itemCount.coerceAtLeast(1))
    }

    fun markSuccess(downloadIds: List<String>) {
        mutableState.value = InstagramDownloadState.Success(downloadIds)
    }

    private suspend fun resolveWithSessionOrPrompt(
        normalized: InstagramNormalizedUrl,
        originalError: InstagramError,
        operation: Long,
    ): InstagramCoordinatorResult {
        if (!sessionProvider.currentContext(normalized.canonicalUrl).authenticated) {
            val error = when (originalError) {
                InstagramError.ChallengeRequired -> InstagramError.ChallengeRequired
                InstagramError.PrivateOrUnauthorized -> InstagramError.PrivateOrUnauthorized
                else -> InstagramError.LoginRequired
            }
            updateState(
                operation,
                InstagramDownloadState.LoginRequired(
                    canonicalUrl = normalized.canonicalUrl,
                    reason = error,
                ),
            )
            return InstagramCoordinatorResult.Failure(error)
        }

        updateState(operation, InstagramDownloadState.ResolvingWithSession)
        return when (val authenticated = authenticatedResolver.resolve(normalized)) {
            is InstagramResolutionAttempt.Success -> finish(authenticated.result, operation)
            is InstagramResolutionAttempt.NeedsSession -> {
                updateState(
                    operation,
                    InstagramDownloadState.LoginRequired(
                        canonicalUrl = normalized.canonicalUrl,
                        reason = authenticated.error,
                    ),
                )
                InstagramCoordinatorResult.Failure(authenticated.error)
            }
            is InstagramResolutionAttempt.Failure -> {
                updateState(operation, InstagramDownloadState.Error(authenticated.error))
                InstagramCoordinatorResult.Failure(authenticated.error)
            }
        }
    }

    private fun finish(
        result: InstagramMediaResult,
        operation: Long,
    ): InstagramCoordinatorResult {
        val adapted = adapter.adapt(result)
        if (adapted.variants.isEmpty()) {
            val error = adapted.drmReason?.let { InstagramError.Unknown(it) }
                ?: InstagramError.NoMediaFound
            updateState(operation, InstagramDownloadState.Error(error))
            return InstagramCoordinatorResult.Failure(error)
        }
        updateState(operation, InstagramDownloadState.MediaFound(result))
        return InstagramCoordinatorResult.Success(result, adapted.variants)
    }

    private fun updateState(operation: Long, value: InstagramDownloadState) {
        if (operationGeneration.get() == operation) {
            mutableState.value = value
        }
    }

    private fun selectRecipeVariant(
        variants: List<MediaVariant>,
        recipe: InstagramResolutionRecipe,
    ): MediaVariant? {
        val sameIndex = variants.filter { it.instagramRecipe?.mediaIndex == recipe.mediaIndex }
        return sameIndex.firstOrNull {
            it.instagramRecipe?.selectedQualityKey == recipe.selectedQualityKey
        } ?: sameIndex.minByOrNull { variant ->
            qualityDistance(variant, recipe.selectedQualityKey)
        }
    }

    private fun qualityDistance(variant: MediaVariant, qualityKey: String?): Int {
        val targetHeight = qualityKey
            ?.split(':', '|')
            ?.firstNotNullOfOrNull(String::toIntOrNull)
            ?: return 0
        return kotlin.math.abs((variant.height ?: targetHeight) - targetHeight)
    }
}
