package com.sirketadi.videocep.browser

/** Pure mapping kept outside WebViewClient so it can be unit tested. */
object BrowserFailureMapper {
    fun fromWebViewError(errorCode: Int, description: String?): BrowserFailure = when (errorCode) {
        ERROR_HOST_LOOKUP -> BrowserFailure.DnsFailure
        ERROR_TIMEOUT -> BrowserFailure.Timeout
        ERROR_CONNECT, ERROR_IO -> BrowserFailure.ConnectionReset
        ERROR_TOO_MANY_REQUESTS, ERROR_REDIRECT_LOOP -> BrowserFailure.TooManyRedirects
        ERROR_UNSAFE_RESOURCE -> BrowserFailure.UnsafeRedirect
        ERROR_UNSUPPORTED_SCHEME -> BrowserFailure.UnsupportedScheme(null)
        ERROR_FAILED_SSL_HANDSHAKE -> BrowserFailure.SslError(errorCode)
        else -> BrowserFailure.Unknown(errorCode, description)
    }

    // Values are Android WebViewClient error codes. Keeping them here avoids
    // pulling Android classes into the unit-testable mapper.
    internal const val ERROR_HOST_LOOKUP = -2
    internal const val ERROR_CONNECT = -6
    internal const val ERROR_IO = -7
    internal const val ERROR_TIMEOUT = -8
    internal const val ERROR_REDIRECT_LOOP = -9
    internal const val ERROR_UNSUPPORTED_SCHEME = -10
    internal const val ERROR_FAILED_SSL_HANDSHAKE = -11
    internal const val ERROR_TOO_MANY_REQUESTS = -15
    internal const val ERROR_UNSAFE_RESOURCE = -16
}
