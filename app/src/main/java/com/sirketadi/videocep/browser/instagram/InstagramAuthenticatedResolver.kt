package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.DebugLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class InstagramAuthenticatedResolver(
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
            val context = sessionProvider.currentContext(url.canonicalUrl)
            if (!context.authenticated) {
                return@withContext InstagramResolutionAttempt.NeedsSession(InstagramError.LoginRequired)
            }
            var lastError: InstagramError = InstagramError.NoMediaFound
            for (target in authenticatedTargets(url)) {
                when (val result = requestAndParse(target, url, context)) {
                    is InstagramResolutionAttempt.Success -> return@withContext result
                    is InstagramResolutionAttempt.NeedsSession -> return@withContext result
                    is InstagramResolutionAttempt.Failure -> {
                        if (result.error == InstagramError.RateLimited) {
                            return@withContext result
                        }
                        lastError = result.error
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
            .header("Accept", "application/json,text/html;q=0.9,*/*;q=0.7")
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                DebugLogger.log(
                    "INSTAGRAM_SESSION_ATTEMPT",
                    "target=${target.substringBefore('?')} | status=${response.code}",
                )
                response.header("Location")?.let { location ->
                    if (location.contains("/accounts/login", true)) {
                        return InstagramResolutionAttempt.NeedsSession(InstagramError.SessionExpired)
                    }
                    if (location.contains("/challenge/", true)) {
                        return InstagramResolutionAttempt.NeedsSession(InstagramError.ChallengeRequired)
                    }
                }
                when (response.code) {
                    401 -> return InstagramResolutionAttempt.NeedsSession(InstagramError.SessionExpired)
                    403 -> return InstagramResolutionAttempt.NeedsSession(InstagramError.PrivateOrUnauthorized)
                    404 -> return InstagramResolutionAttempt.Failure(InstagramError.ContentNotFound)
                    429 -> return InstagramResolutionAttempt.Failure(InstagramError.RateLimited)
                    !in 200..299 -> return InstagramResolutionAttempt.Failure(
                        InstagramError.HttpError(response.code),
                    )
                }
                val body = response.peekBody(MAX_RESPONSE_BYTES).string()
                when (
                    val parsed = parser.parse(
                        body = body,
                        sourceUrl = response.request.url.toString(),
                        canonicalUrl = normalized.canonicalUrl,
                        resolverMode = InstagramResolverMode.AUTHENTICATED,
                        mediaHeaders = { mediaUrl ->
                            context.headersForMedia(mediaUrl, sessionProvider.targetCookies(mediaUrl))
                        },
                        dashHeaders = context.headersForManifestSegments(),
                    )
                ) {
                    is InstagramParseOutcome.Media -> InstagramResolutionAttempt.Success(parsed.result)
                    InstagramParseOutcome.LoginRequired ->
                        InstagramResolutionAttempt.NeedsSession(InstagramError.SessionExpired)
                    InstagramParseOutcome.ChallengeRequired ->
                        InstagramResolutionAttempt.NeedsSession(InstagramError.ChallengeRequired)
                    InstagramParseOutcome.PrivateOrUnauthorized ->
                        InstagramResolutionAttempt.NeedsSession(InstagramError.PrivateOrUnauthorized)
                    InstagramParseOutcome.ContentNotFound ->
                        InstagramResolutionAttempt.Failure(InstagramError.ContentNotFound)
                    InstagramParseOutcome.RegionRestricted ->
                        InstagramResolutionAttempt.Failure(InstagramError.RegionRestricted)
                    InstagramParseOutcome.RateLimited ->
                        InstagramResolutionAttempt.Failure(InstagramError.RateLimited)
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
                "INSTAGRAM_SESSION_FAILED",
                "type=${error.javaClass.simpleName}",
            )
            InstagramResolutionAttempt.Failure(InstagramError.Unknown("Instagram oturumuyla çözümleme başarısız oldu."))
        }
    }

    private fun authenticatedTargets(url: InstagramNormalizedUrl): List<String> = buildList {
        add(url.canonicalUrl + "?__a=1&__d=dis")
        add(url.canonicalUrl)
        if (url.type == InstagramUrlType.STORY) {
            url.mediaId?.let { add("https://www.instagram.com/api/v1/media/$it/info/") }
        } else {
            add(url.canonicalUrl + "embed/captioned/")
        }
    }.distinct()

    private companion object {
        const val MAX_RESPONSE_BYTES = 4L * 1024L * 1024L
    }
}
