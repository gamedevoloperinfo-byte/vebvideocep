package com.sirketadi.videocep.browser.instagram

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

enum class InstagramUrlType {
    POST,
    REEL,
    TV,
    STORY,
}

data class InstagramNormalizedUrl(
    val originalUrl: String,
    val canonicalUrl: String,
    val type: InstagramUrlType,
    val shortcode: String?,
    val mediaId: String?,
    val username: String?,
)

class InstagramUrlNormalizer(
    client: OkHttpClient,
    private val maxRedirects: Int = 5,
) {
    private val redirectClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun normalize(input: String): Result<InstagramNormalizedUrl> = withContext(Dispatchers.IO) {
        val extracted = extractUrl(input) ?: return@withContext Result.failure(InvalidInstagramUrl())
        val unwrapped = unwrapInstagramRedirect(extracted) ?: extracted
        val direct = parseCanonical(unwrapped)
        if (direct != null && !requiresRedirectLookup(unwrapped)) {
            return@withContext Result.success(direct)
        }
        if (!requiresRedirectLookup(unwrapped)) {
            return@withContext Result.failure(UnsupportedInstagramUrl())
        }

        var current = unwrapped
        repeat(maxRedirects + 1) { redirectIndex ->
            parseCanonical(current)?.takeIf { !requiresRedirectLookup(current) }?.let {
                return@withContext Result.success(it)
            }
            if (redirectIndex == maxRedirects) {
                return@withContext Result.failure(TooManyInstagramRedirects())
            }
            val uri = parseSafeInstagramUri(current)
                ?: return@withContext Result.failure(InvalidInstagramUrl())
            val request = Request.Builder()
                .url(uri.toString())
                .header("User-Agent", SAFE_REDIRECT_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                .get()
                .build()
            val next = try {
                redirectClient.newCall(request).execute().use { response ->
                    if (response.code in 300..399) {
                        response.header("Location")?.let { location ->
                            response.request.url.resolve(location)?.toString()
                        }
                    } else if (response.code in 200..299) {
                        extractCanonicalFromHtml(
                            response.peekBody(MAX_REDIRECT_HTML_BYTES).string(),
                        )
                    } else {
                        null
                    }
                }
            } catch (error: IOException) {
                return@withContext Result.failure(error)
            } catch (error: Exception) {
                return@withContext Result.failure(InvalidInstagramUrl())
            } ?: return@withContext Result.failure(UnsupportedInstagramUrl())
            if (!isAllowedInstagramHost(next)) {
                return@withContext Result.failure(UnsafeInstagramRedirect())
            }
            val resolved = unwrapInstagramRedirect(next) ?: next
            if (resolved == current) {
                return@withContext Result.failure(UnsupportedInstagramUrl())
            }
            current = resolved
        }
        Result.failure(InvalidInstagramUrl())
    }

    fun normalizeWithoutNetwork(input: String): InstagramNormalizedUrl? {
        val extracted = extractUrl(input) ?: return null
        return parseCanonical(unwrapInstagramRedirect(extracted) ?: extracted)
    }

    fun extractUrl(input: String): String? = INSTAGRAM_URL.find(input.trim())
        ?.value
        ?.trimEnd('.', ',', ';', ':', ')', ']', '}', '\'', '"')

    private fun parseCanonical(value: String): InstagramNormalizedUrl? =
        parseCanonicalInstagramUrl(value)

    private fun unwrapInstagramRedirect(value: String): String? {
        val uri = parseSafeInstagramUri(value) ?: return null
        if (uri.host.orEmpty().lowercase() != "l.instagram.com") return null
        val parameters = uri.rawQuery.orEmpty().split('&').mapNotNull { pair ->
            val name = pair.substringBefore('=').lowercase()
            val encodedValue = pair.substringAfter('=', "")
            if (name !in REDIRECT_QUERY_NAMES || encodedValue.isBlank()) return@mapNotNull null
            runCatching {
                URLDecoder.decode(encodedValue, StandardCharsets.UTF_8.name())
            }.getOrNull()
        }
        return parameters.firstOrNull(::isAllowedInstagramHost)
    }


    private fun extractCanonicalFromHtml(body: String): String? {
        val candidates = buildList {
            LINK_TAG.findAll(body).take(MAX_REDIRECT_HTML_TAGS).forEach { match ->
                val attributes = htmlAttributes(match.value)
                val relTokens = attributes["rel"]
                    .orEmpty()
                    .lowercase()
                    .split(Regex("\\s+"))
                if ("canonical" in relTokens) {
                    attributes["href"]?.let(::add)
                }
            }
            META_TAG.findAll(body).take(MAX_REDIRECT_HTML_TAGS).forEach { match ->
                val attributes = htmlAttributes(match.value)
                val key = attributes["property"] ?: attributes["name"]
                if (key.equals("og:url", ignoreCase = true)) {
                    attributes["content"]?.let(::add)
                }
            }
        }
        return candidates.asSequence()
            .map(::decodeHtmlAttribute)
            .firstOrNull { candidate ->
                isAllowedInstagramHost(candidate) && parseCanonical(candidate) != null
            }
    }

    private fun htmlAttributes(tag: String): Map<String, String> =
        HTML_ATTRIBUTE.findAll(tag).associate { match ->
            match.groupValues[1].lowercase() to match.groupValues[3]
        }

    private fun decodeHtmlAttribute(value: String): String = value
        .replace("&amp;", "&")
        .replace("&#39;", "'")
        .replace("&quot;", "\"")
        .trim()

    private fun requiresRedirectLookup(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        val host = uri.host.orEmpty().lowercase()
        return host == "l.instagram.com" ||
            host == "instagr.am" ||
            host == "www.instagr.am" ||
            uri.path.orEmpty().startsWith("/share/")
    }

    private fun parseSafeInstagramUri(value: String): URI? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) &&
            !uri.scheme.equals("http", ignoreCase = true)
        ) return null
        if (!isAllowedInstagramHost(value)) return null
        if (uri.userInfo != null || uri.host.isNullOrBlank()) return null
        if (uri.port !in setOf(-1, 80, 443)) return null
        return URI(
            "https",
            null,
            uri.host.lowercase(),
            -1,
            uri.rawPath.orEmpty().ifBlank { "/" },
            uri.rawQuery,
            null,
        )
    }

    private fun isAllowedInstagramHost(value: String): Boolean {
        val host = runCatching { URI(value).host.orEmpty().lowercase() }.getOrDefault("")
        return host in ALLOWED_HOSTS
    }

    internal class InvalidInstagramUrl : IllegalArgumentException("INVALID_INSTAGRAM_URL")
    internal class UnsupportedInstagramUrl : IllegalArgumentException("UNSUPPORTED_INSTAGRAM_URL")
    internal class UnsafeInstagramRedirect : IllegalArgumentException("UNSAFE_INSTAGRAM_REDIRECT")
    internal class TooManyInstagramRedirects : IllegalArgumentException("TOO_MANY_INSTAGRAM_REDIRECTS")

    private companion object {
        val ALLOWED_HOSTS = setOf(
            "instagram.com",
            "www.instagram.com",
            "m.instagram.com",
            "l.instagram.com",
            "instagr.am",
            "www.instagr.am",
        )
        val REDIRECT_QUERY_NAMES = setOf("u", "url", "q")
        val INSTAGRAM_URL = Regex(
            """https?://(?:www[.]|m[.]|l[.])?(?:instagram[.]com|instagr[.]am)/[^\s<>\"']+""",
            RegexOption.IGNORE_CASE,
        )
        const val SAFE_REDIRECT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
        const val MAX_REDIRECT_HTML_BYTES = 512L * 1024L
        const val MAX_REDIRECT_HTML_TAGS = 100
        val LINK_TAG = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
        val META_TAG = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
        val HTML_ATTRIBUTE = Regex(
            """([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(["'])(.*?)\2""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
    }
}

internal fun parseCanonicalInstagramUrl(value: String): InstagramNormalizedUrl? {
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true) &&
        !uri.scheme.equals("http", ignoreCase = true)
    ) return null
    val host = uri.host.orEmpty().lowercase()
    if (host !in setOf("instagram.com", "www.instagram.com", "m.instagram.com")) return null
    if (uri.userInfo != null || uri.port !in setOf(-1, 80, 443)) return null
    val segments = uri.path.orEmpty().split('/').filter(String::isNotBlank)
    if (segments.size < 2) return null

    val first = segments[0].lowercase()
    val type = when (first) {
        "p" -> InstagramUrlType.POST
        "reel", "reels" -> InstagramUrlType.REEL
        "tv" -> InstagramUrlType.TV
        "stories" -> InstagramUrlType.STORY
        else -> return null
    }

    val canonicalPath: String
    val shortcode: String?
    val mediaId: String?
    val username: String?
    if (type == InstagramUrlType.STORY) {
        username = segments.getOrNull(1)
            ?.takeIf { Regex("[A-Za-z0-9._]{1,64}").matches(it) }
            ?: return null
        mediaId = segments.getOrNull(2)?.takeIf { it.all(Char::isDigit) }
        shortcode = null
        canonicalPath = buildString {
            append("/stories/").append(username).append('/')
            mediaId?.let { append(it).append('/') }
        }
    } else {
        shortcode = segments.getOrNull(1)
            ?.takeIf { Regex("[A-Za-z0-9_-]{3,128}").matches(it) }
            ?: return null
        mediaId = null
        username = null
        val canonicalPrefix = if (type == InstagramUrlType.REEL) "reel" else first
        canonicalPath = "/$canonicalPrefix/$shortcode/"
    }

    return InstagramNormalizedUrl(
        originalUrl = value,
        canonicalUrl = URI("https", "www.instagram.com", canonicalPath, null).toString(),
        type = type,
        shortcode = shortcode,
        mediaId = mediaId,
        username = username,
    )
}

