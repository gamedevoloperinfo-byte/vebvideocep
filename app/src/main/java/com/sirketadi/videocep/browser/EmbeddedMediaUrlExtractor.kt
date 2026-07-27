package com.sirketadi.videocep.browser

import java.net.URI
import java.net.URLDecoder

/**
 * Finds absolute HTTP(S) URLs carried inside query values. Players commonly
 * report or bootstrap an opaque manifest URL through another request.
 */
internal object EmbeddedMediaUrlExtractor {
    fun extract(containerUrl: String, limit: Int = 5): List<String> {
        val uri = runCatching { URI(containerUrl) }.getOrNull() ?: return emptyList()
        val query = uri.rawQuery ?: return emptyList()
        if (limit <= 0) return emptyList()

        return query.split('&')
            .asSequence()
            .map { it.substringAfter('=', "") }
            .filter(String::isNotBlank)
            .mapNotNull(::decodeHttpUrl)
            .filterNot { it == containerUrl }
            .distinct()
            .take(limit)
            .toList()
    }

    /**
     * Extracts media addresses embedded in JSON/bootstrap responses. Common
     * JSON slash and ampersand escapes are normalized before validation.
     */
    fun extractFromText(text: String, limit: Int = 12): List<String> {
        if (limit <= 0 || text.isBlank()) return emptyList()
        val normalized = text
            .take(MAX_TEXT_LENGTH)
            .replace("\\u002F", "/", ignoreCase = true)
            .replace("\\u0026", "&", ignoreCase = true)
            .replace("\\/", "/")
            .replace("\\u003D", "=", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
        val keyedVideoUrls = VIDEO_URL_FIELD.findAll(normalized)
            .map { it.groupValues[1] }
        val genericMediaUrls = ABSOLUTE_URL.findAll(normalized)
            .map { it.value.trimEnd(',', ')', ']', '}') }
            .filter(::looksLikeMediaAddress)
        return (keyedVideoUrls + genericMediaUrls)
            .mapNotNull(::decodeHttpUrl)
            .distinct()
            .take(limit)
            .toList()
    }

    private fun decodeHttpUrl(rawValue: String): String? {
        var value = rawValue
        repeat(MAX_DECODE_PASSES) {
            value = runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }
                .getOrDefault(value)
        }
        if (value.length > MAX_URL_LENGTH) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in HTTP_SCHEMES || uri.host.isNullOrBlank()) return null
        return value
    }

    private fun looksLikeMediaAddress(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val path = uri.path.orEmpty().lowercase()
        val extension = path.substringAfterLast('.', "")
        return extension in MEDIA_EXTENSIONS ||
            url.contains("manifest", ignoreCase = true) ||
            url.contains("playlist", ignoreCase = true) ||
            url.contains("playback", ignoreCase = true)
    }

    private const val MAX_DECODE_PASSES = 2
    private const val MAX_URL_LENGTH = 8 * 1024
    private const val MAX_TEXT_LENGTH = 2 * 1024 * 1024
    private val HTTP_SCHEMES = setOf("http", "https")
    private val MEDIA_EXTENSIONS = setOf(
        "m3u8", "mpd", "mp4", "webm", "m4v", "mov", "mkv", "3gp",
        "mp3", "m4a", "aac", "ogg", "opus", "wav",
    )
    private val ABSOLUTE_URL = Regex("""https?://[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
    private val VIDEO_URL_FIELD = Regex(
        """"(?:video_url|videoUrl|playback_url|playbackUrl|contentUrl)"\s*:\s*"([^"]+)"""",
        RegexOption.IGNORE_CASE,
    )
}
