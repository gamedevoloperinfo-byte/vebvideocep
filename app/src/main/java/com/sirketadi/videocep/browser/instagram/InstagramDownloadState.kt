package com.sirketadi.videocep.browser.instagram

sealed interface InstagramDownloadState {
    data object Idle : InstagramDownloadState
    data object ValidatingUrl : InstagramDownloadState
    data object ResolvingPublic : InstagramDownloadState
    data object ResolvingWithSession : InstagramDownloadState
    data class LoginRequired(
        val canonicalUrl: String?,
        val reason: InstagramError = InstagramError.LoginRequired,
    ) : InstagramDownloadState
    data class MediaFound(val result: InstagramMediaResult) : InstagramDownloadState
    data class Enqueuing(val itemCount: Int) : InstagramDownloadState
    data class Success(val downloadIds: List<String>) : InstagramDownloadState
    data class Error(val error: InstagramError) : InstagramDownloadState
}
