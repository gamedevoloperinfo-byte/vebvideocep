package com.sirketadi.videocep.browser

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

internal class MediaCompatibilityInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        var response = chain.proceed(request)
        if (response.code != HTTP_FORBIDDEN || request.method !in RETRYABLE_METHODS) {
            return response
        }

        if (request.header("Origin") != null) {
            response.close()
            request = request.withoutHeader("Origin")
            response = chain.proceed(request)
        }
        if (response.code == HTTP_FORBIDDEN && request.header("Referer") != null) {
            response.close()
            request = request.withoutHeader("Referer")
            response = chain.proceed(request)
        }
        return response
    }

    private fun Request.withoutHeader(name: String): Request =
        newBuilder().removeHeader(name).build()

    private companion object {
        const val HTTP_FORBIDDEN = 403
        val RETRYABLE_METHODS = setOf("GET", "HEAD")
    }
}
