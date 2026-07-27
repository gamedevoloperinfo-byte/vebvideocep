package com.sirketadi.videocep.browser.instagram

import android.content.Context
import com.sirketadi.videocep.browser.MediaHttpClientFactory
import com.sirketadi.videocep.browser.MediaKind
import com.sirketadi.videocep.browser.MediaVariant

class InstagramDownloadRefreshResolver(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val client = MediaHttpClientFactory.create()
    private val sessionProvider = InstagramSessionProvider(appContext)
    private val coordinator = InstagramDownloadCoordinator(
        normalizer = InstagramUrlNormalizer(client),
        publicResolver = InstagramPublicResolver(
            client = client,
            parser = InstagramResponseParser(),
            sessionProvider = sessionProvider,
        ),
        authenticatedResolver = InstagramAuthenticatedResolver(
            client = client,
            parser = InstagramResponseParser(),
            sessionProvider = sessionProvider,
        ),
        sessionProvider = sessionProvider,
        adapter = InstagramMediaAdapter(),
    )

    suspend fun refresh(
        recipe: InstagramResolutionRecipe,
        expectedKind: MediaKind,
    ): MediaVariant? {
        val result = coordinator.refresh(recipe) as? InstagramCoordinatorResult.Success
            ?: return null
        return result.variants.firstOrNull { it.kind == expectedKind }
            ?: result.variants.firstOrNull()
    }
}
