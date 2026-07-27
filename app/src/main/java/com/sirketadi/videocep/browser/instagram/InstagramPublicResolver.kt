package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.DebugLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

sealed interface InstagramResolutionAttempt {
    data class Success(val result: InstagramMediaResult) : InstagramResolutionAttempt
    data class NeedsSession(val error: InstagramError) : InstagramResolutionAttempt
    data class Failure(val error: InstagramError) : InstagramResolutionAttempt
}

class InstagramPublicResolver(
    client: OkHttpClient,
    private val parser: InstagramResponseParser,
    private val sessionProvider: InstagramSessionProvider,
) {
    private val client = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun resolve(url: InstagramNormalizedUrl): InstagramResolutionAttempt =
        withContext(Dispatchers.IO) {
            val context = sessionProvider.publicContext(url.canonicalUrl)
            var lastError: InstagramError = InstagramError.NoMediaFound
            for (target in publicTargets(url)) {
                when (val attempt = requestAndParse(target, url, context)) {
                    is InstagramResolutionAttempt.Success -> return@withContext attempt
                    is InstagramResolutionAttempt.NeedsSession -> return@withContext attempt
                    is InstagramResolutionAttempt.Failure -> {
                        if (attempt.error == InstagramError.RateLimited) {
                            return@withContext attempt
                        }
                        lastError = prefer(lastError, attempt.error)
                    }
                }
            }
            InstagramResolutionAttempt.Failure(lastError)
        }

    private fun requestAndParse(
        target: String,
        normalized: InstagramNormalizedUrl,
        context: InstagramRequestContext,
    ): InstagramResolutionAttempt {
        val request = Request.Builder()
            .url(target)
            .apply {
                context.headersForPage(target).forEach { (name, value) -> header(name, value) }
            }
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.7")
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                DebugLogger.log(
                    "INSTAGRAM_PUBLIC_ATTEMPT",
                    "target=${target.substringBefore('?')} | status=${response.code}",
                )
                response.header("Location")?.let { location ->
                    if (location.contains("/accounts/login", true)) {
                        return InstagramResolutionAttempt.NeedsSession(InstagramError.LoginRequired)
                    }
                    if (location.contains("/challenge/", true)) {
                        return InstagramResolutionAttempt.NeedsSession(InstagramError.ChallengeRequired)
                    }
                }
                mapHttpFailure(response.code)?.let { return it }
                val body = response.peekBody(MAX_RESPONSE_BYTES).string()
                when (
                    val parsed = parser.parse(
                        body = body,
                        sourceUrl = response.request.url.toString(),
                        canonicalUrl = normalized.canonicalUrl,
                        resolverMode = InstagramResolverMode.PUBLIC,
                        mediaHeaders = { mediaUrl ->
                            context.headersForMedia(mediaUrl, null)
                        },
                        dashHeaders = context.headersForManifestSegments(),
                    )
                ) {
                    is InstagramParseOutcome.Media -> InstagramResolutionAttempt.Success(parsed.result)
                    InstagramParseOutcome.LoginRequired ->
                        InstagramResolutionAttempt.NeedsSession(InstagramError.LoginRequired)
                    InstagramParseOutcome.ChallengeRequired ->
                        InstagramResolutionAttempt.NeedsSession(InstagramError.ChallengeRequired)
                    InstagramParseOutcome.PrivateOrUnauthorized ->
                        InstagramResolutionAttempt.NeedsSession(InstagramError.PrivateOrUnauthorized)
                    InstagramParseOutcome.RateLimited ->
                        InstagramResolutionAttempt.Failure(InstagramError.RateLimited)
                    InstagramParseOutcome.ContentNotFound ->
                        InstagramResolutionAttempt.Failure(InstagramError.ContentNotFound)
                    InstagramParseOutcome.RegionRestricted ->
                        InstagramResolutionAttempt.Failure(InstagramError.RegionRestricted)
                    InstagramParseOutcome.NoMediaFound ->
                        InstagramResolutionAttempt.Failure(InstagramError.NoMediaFound)
                    InstagramParseOutcome.Malformed ->
                        InstagramResolutionAttempt.Failure(InstagramError.ParserChanged)
                }
            }
        } catch (_: IOException) {
            InstagramResolutionAttempt.Failure(InstagramError.NetworkUnavailable)
        } catch (error: Exception) {
            DebugLogger.log(
                "INSTAGRAM_PUBLIC_FAILED",
                "type=${error.javaClass.simpleName}",
            )
            InstagramResolutionAttempt.Failure(InstagramError.Unknown("Instagram bağlantısı çözümlenemedi."))
        }
    }

    private fun publicTargets(url: InstagramNormalizedUrl): List<String> = buildList {
        add(url.canonicalUrl)
        if (url.type != InstagramUrlType.STORY) {
            add(url.canonicalUrl + "embed/captioned/")
            add(url.canonicalUrl + "embed/")
        }
    }.distinct()

    private fun mapHttpFailure(code: Int): InstagramResolutionAttempt? = when (code) {
        in 200..299 -> null
        401, 403 -> InstagramResolutionAttempt.NeedsSession(InstagramError.LoginRequired)
        404 -> InstagramResolutionAttempt.Failure(InstagramError.ContentNotFound)
        429 -> InstagramResolutionAttempt.Failure(InstagramError.RateLimited)
        else -> InstagramResolutionAttempt.Failure(InstagramError.HttpError(code))
    }

    private fun prefer(current: InstagramError, next: InstagramError): InstagramError = when {
        next is InstagramError.NetworkUnavailable -> next
        next is InstagramError.RateLimited -> next
        next is InstagramError.ContentNotFound -> next
        current is InstagramError.NoMediaFound -> next
        else -> current
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 4L * 1024L * 1024L
    }
}
