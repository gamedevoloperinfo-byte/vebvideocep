package com.sirketadi.videocep.browser

import android.net.Uri

object MediaClassifier {
    private val directExtensions = setOf(
        "mp4", "webm", "m4v", "mov", "mkv", "3gp",
        "mp3", "m4a", "aac", "ogg", "opus", "wav",
    )

    val segmentExtensions = setOf("ts", "m4s", "m4f", "cmfv", "cmfa")

    fun classify(url: String, mimeType: String? = null): MediaKind {
        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        if (normalizedMime.contains("mpegurl")) return MediaKind.HLS
        if (normalizedMime.contains("dash+xml")) return MediaKind.DASH
        if (normalizedMime.startsWith("video/") || normalizedMime.startsWith("audio/")) {
            return MediaKind.DIRECT
        }
        if (url.startsWith("blob:", ignoreCase = true)) return MediaKind.BLOB

        val path = runCatching { Uri.parse(url).path.orEmpty() }.getOrDefault(url)
        val extension = path.substringAfterLast('.', "").lowercase()
        return when {
            extension == "m3u8" -> MediaKind.HLS
            extension == "mpd" -> MediaKind.DASH
            extension in directExtensions -> MediaKind.DIRECT
            else -> MediaKind.UNKNOWN
        }
    }

    fun isLikelyMedia(url: String): Boolean = classify(url) != MediaKind.UNKNOWN
}
