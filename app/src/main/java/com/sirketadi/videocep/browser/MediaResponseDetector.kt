package com.sirketadi.videocep.browser

import java.net.URI

internal data class DetectedMediaResponse(
    val kind: MediaKind,
    val mimeType: String?,
)

/**
 * Classifies response evidence instead of relying only on URL extensions.
 * This covers extensionless and deliberately disguised HLS/DASH endpoints.
 */
internal object MediaResponseDetector {
    fun detect(
        url: String,
        contentType: String?,
        prefix: ByteArray,
    ): DetectedMediaResponse? {
        val normalizedMime = contentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            .orEmpty()
        val classified = MediaClassifier.classify(url, normalizedMime)
        if (classified != MediaKind.UNKNOWN && classified != MediaKind.BLOB) {
            return DetectedMediaResponse(classified, normalizedMime.ifBlank { null })
        }

        val textPrefix = prefix
            .toString(Charsets.UTF_8)
            .removePrefix("\uFEFF")
            .trimStart()
        if (textPrefix.startsWith("#EXTM3U")) {
            return DetectedMediaResponse(MediaKind.HLS, "application/vnd.apple.mpegurl")
        }
        if (looksLikeDash(textPrefix)) {
            return DetectedMediaResponse(MediaKind.DASH, "application/dash+xml")
        }
        if (looksLikeIsoBaseMedia(prefix)) {
            return DetectedMediaResponse(MediaKind.DIRECT, "video/mp4")
        }
        if (prefix.startsWithBytes(0x1A, 0x45, 0xDF, 0xA3)) {
            return DetectedMediaResponse(MediaKind.DIRECT, "video/webm")
        }
        if (prefix.startsWithAscii("OggS")) {
            return DetectedMediaResponse(MediaKind.DIRECT, "application/ogg")
        }
        if (prefix.startsWithAscii("ID3")) {
            return DetectedMediaResponse(MediaKind.DIRECT, "audio/mpeg")
        }
        if (
            prefix.startsWithAscii("RIFF") &&
            prefix.size >= 12 &&
            (prefix.asciiAt(8, "WAVE") || prefix.asciiAt(8, "AVI "))
        ) {
            val mime = if (prefix.asciiAt(8, "WAVE")) "audio/wav" else "video/x-msvideo"
            return DetectedMediaResponse(MediaKind.DIRECT, mime)
        }
        return null
    }

    fun shouldProbe(
        url: String,
        pageUrl: String = "",
        method: String,
        isMainFrame: Boolean,
        headers: Map<String, String>,
    ): Boolean {
        if (isMainFrame || !method.equals("GET", ignoreCase = true)) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase() !in HTTP_SCHEMES || uri.host.isNullOrBlank()) return false

        val extension = uri.path.orEmpty().substringAfterLast('.', "").lowercase()
        if (extension in DEFINITELY_STATIC_EXTENSIONS) return false
        if (RemoteCaptureRules.shouldForceProbe(pageUrl, url)) return true
        val destination = headers.header("sec-fetch-dest").lowercase()
        val accept = headers.header("accept").lowercase()
        return destination.isBlank() ||
            destination in PROBE_DESTINATIONS ||
            accept.contains("video/") ||
            accept.contains("audio/") ||
            accept.contains("mpegurl") ||
            accept.contains("dash+xml")
    }

    private fun looksLikeDash(text: String): Boolean {
        val sample = text.take(TEXT_SIGNATURE_LIMIT)
        return sample.startsWith("<MPD", ignoreCase = true) ||
            (
                sample.startsWith("<?xml", ignoreCase = true) &&
                    DASH_TAG.containsMatchIn(sample)
                )
    }

    private fun looksLikeIsoBaseMedia(bytes: ByteArray): Boolean =
        bytes.size >= 12 && bytes.asciiAt(4, "ftyp")

    private fun ByteArray.startsWithAscii(value: String): Boolean = asciiAt(0, value)

    private fun ByteArray.startsWithBytes(vararg values: Int): Boolean =
        size >= values.size && values.indices.all { index -> this[index].toInt() and 0xff == values[index] }

    private fun ByteArray.asciiAt(offset: Int, value: String): Boolean =
        size >= offset + value.length &&
            value.indices.all { index -> this[offset + index].toInt() == value[index].code }

    private fun Map<String, String>.header(name: String): String =
        entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value.orEmpty()

    private val HTTP_SCHEMES = setOf("http", "https")
    private val PROBE_DESTINATIONS = setOf("audio", "empty", "track", "video")
    private val DEFINITELY_STATIC_EXTENSIONS = setOf(
        "avif", "bmp", "css", "cur", "eot", "gif", "ico", "jpeg", "jpg",
        "js", "map", "otf", "png", "svg", "ttf", "webp", "woff", "woff2",
    )
    private val DASH_TAG = Regex("<(?:[A-Za-z0-9_-]+:)?MPD(?:\\s|>)", RegexOption.IGNORE_CASE)
    private const val TEXT_SIGNATURE_LIMIT = 16 * 1024
}
