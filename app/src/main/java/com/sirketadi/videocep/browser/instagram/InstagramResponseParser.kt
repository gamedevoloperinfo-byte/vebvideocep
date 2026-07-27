package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.MediaKind
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import java.util.Locale

sealed interface InstagramParseOutcome {
    data class Media(val result: InstagramMediaResult) : InstagramParseOutcome
    data object LoginRequired : InstagramParseOutcome
    data object PrivateOrUnauthorized : InstagramParseOutcome
    data object ContentNotFound : InstagramParseOutcome
    data object RegionRestricted : InstagramParseOutcome
    data object RateLimited : InstagramParseOutcome
    data object ChallengeRequired : InstagramParseOutcome
    data object NoMediaFound : InstagramParseOutcome
    data object Malformed : InstagramParseOutcome
}

class InstagramResponseParser {
    fun parse(
        body: String,
        sourceUrl: String,
        canonicalUrl: String,
        resolverMode: InstagramResolverMode,
        mediaHeaders: (String) -> Map<String, String>,
        dashHeaders: Map<String, String>,
    ): InstagramParseOutcome {
        if (body.isBlank()) return InstagramParseOutcome.NoMediaFound
        classify(body, sourceUrl)?.let { return it }

        val collector = Collector(mediaHeaders, dashHeaders)
        parseHtmlMetadata(body, collector)
        extractJsonDocuments(body).forEach { document ->
            runCatching { walkJson(document, collector, mediaIndex = 0, depth = 0) }
        }

        val items = collector.toItems()
        if (items.isEmpty()) return InstagramParseOutcome.NoMediaFound
        val title = items.firstNotNullOfOrNull(InstagramMediaItem::title)
        val mediaId = items.firstNotNullOfOrNull(InstagramMediaItem::mediaId)
        return InstagramParseOutcome.Media(
            InstagramMediaResult(
                canonicalUrl = canonicalUrl,
                mediaId = mediaId,
                title = title,
                thumbnailUrl = items.firstNotNullOfOrNull(InstagramMediaItem::thumbnailUrl),
                items = items,
                resolverMode = resolverMode,
            ),
        )
    }

    private fun classify(body: String, sourceUrl: String): InstagramParseOutcome? {
        val sample = body.take(MAX_CLASSIFICATION_CHARS).lowercase(Locale.US)
        val source = sourceUrl.lowercase(Locale.US)
        return when {
            source.contains("/challenge/") ||
                sample.contains("challenge_required") ||
                sample.contains("checkpoint_required") ||
                sample.contains("/challenge/") -> InstagramParseOutcome.ChallengeRequired

            sample.contains("please wait a few minutes") ||
                sample.contains("rate_limit_error") ||
                sample.contains("too many requests") -> InstagramParseOutcome.RateLimited

            source.contains("/accounts/login") ||
                sample.contains("login_required") ||
                (sample.contains("accounts/login") && sample.contains("log in")) ->
                InstagramParseOutcome.LoginRequired

            sample.contains("this account is private") ||
                sample.contains("not authorized to view") ||
                sample.contains("private account") -> InstagramParseOutcome.PrivateOrUnauthorized

            sample.contains("not available in your region") ||
                sample.contains("not available in your country") ||
                sample.contains("country_block") ||
                sample.contains("geo_block") -> InstagramParseOutcome.RegionRestricted

            sample.contains("page isn't available") ||
                sample.contains("page isn’t available") ||
                sample.contains("media not found") ||
                sample.contains("content unavailable") -> InstagramParseOutcome.ContentNotFound

            else -> null
        }
    }

    private fun parseHtmlMetadata(body: String, collector: Collector) {
        val meta = linkedMapOf<String, String>()
        META_TAG.findAll(body).take(MAX_META_TAGS).forEach { match ->
            val attributes = ATTRIBUTE.findAll(match.value).associate { attribute ->
                attribute.groupValues[1].lowercase(Locale.US) to
                    htmlDecode(attribute.groupValues[3])
            }
            val key = attributes["property"] ?: attributes["name"] ?: return@forEach
            val content = attributes["content"] ?: return@forEach
            meta[key.lowercase(Locale.US)] = content
        }

        val title = meta["og:title"] ?: meta["twitter:title"]
        val thumbnail = meta["og:image"] ?: meta["twitter:image"]
        val duration = meta["video:duration"]?.toDoubleOrNull()?.times(1_000)?.toLong()
        listOfNotNull(
            meta["og:video:secure_url"],
            meta["og:video"],
            meta["twitter:player:stream"],
        ).forEach { url ->
            if (isAllowedMediaUrl(url)) {
                collector.addDirect(
                    mediaIndex = 0,
                    mediaId = null,
                    url = url,
                    width = meta["og:video:width"]?.toIntOrNull(),
                    height = meta["og:video:height"]?.toIntOrNull(),
                    bandwidth = null,
                    mimeType = meta["og:video:type"] ?: "video/mp4",
                    title = title,
                    thumbnail = thumbnail,
                    durationMs = duration,
                    sourceLabel = "HTML metadata",
                )
            }
        }
    }

    private fun extractJsonDocuments(body: String): List<Any> {
        val documents = mutableListOf<Any>()
        SCRIPT_TAG.findAll(body).take(MAX_JSON_SCRIPTS).forEach { match ->
            parseJsonValue(htmlDecode(match.groupValues[1]))?.let(documents::add)
        }

        JSON_MARKERS.forEach { marker ->
            var cursor = 0
            repeat(MAX_MARKER_OCCURRENCES) {
                val markerIndex = body.indexOf(marker, cursor, ignoreCase = false)
                if (markerIndex < 0) return@repeat
                val jsonStart = findJsonStart(body, markerIndex + marker.length)
                if (jsonStart >= 0) {
                    extractBalancedJson(body, jsonStart)?.let { (json, end) ->
                        parseJsonValue(json)?.let(documents::add)
                        cursor = end
                    } ?: run { cursor = markerIndex + marker.length }
                } else {
                    cursor = markerIndex + marker.length
                }
            }
        }

        val trimmed = body.trim().removePrefix("for (;;);").trim()
        if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
            parseJsonValue(trimmed)?.let(documents::add)
        }
        return documents
    }

    private fun walkJson(value: Any?, collector: Collector, mediaIndex: Int, depth: Int) {
        if (value == null || value == JSONObject.NULL || depth > MAX_JSON_DEPTH) return
        if (!collector.consumeNode()) return
        when (value) {
            is JSONArray -> {
                for (index in 0 until minOf(value.length(), MAX_ARRAY_ITEMS)) {
                    walkJson(value.opt(index), collector, mediaIndex, depth + 1)
                }
            }
            is JSONObject -> walkObject(value, collector, mediaIndex, depth)
        }
    }

    private fun walkObject(obj: JSONObject, collector: Collector, mediaIndex: Int, depth: Int) {
        val mediaId = firstString(obj, "id", "pk", "media_id")
        val title = extractCaption(obj)
            ?: firstString(obj, "name", "headline", "title", "description")
        val thumbnail = extractThumbnail(obj)
        val durationMs = durationMs(obj)
        val width = firstInt(obj, "width", "original_width")
        val height = firstInt(obj, "height", "original_height")
        val bandwidth = firstLong(obj, "bitrate", "bandwidth")
        val audioUrl = AUDIO_URL_KEYS.firstNotNullOfOrNull { key ->
            obj.optString(key).takeIf(::isAllowedMediaUrl)
        }

        DIRECT_URL_KEYS.forEach { key ->
            obj.optString(key).takeIf(::isAllowedMediaUrl)?.let { url ->
                collector.addDirect(
                    mediaIndex,
                    mediaId,
                    url,
                    width,
                    height,
                    bandwidth,
                    inferMime(url, obj.optString("mime_type")),
                    title,
                    thumbnail,
                    durationMs,
                    key,
                    audioUrl = audioUrl,
                )
            }
        }

        obj.optJSONArray("video_versions")?.let { versions ->
            for (index in 0 until minOf(versions.length(), MAX_VARIANTS_PER_ITEM)) {
                val version = versions.optJSONObject(index) ?: continue
                val url = version.optString("url")
                if (!isAllowedMediaUrl(url)) continue
                collector.addDirect(
                    mediaIndex = mediaIndex,
                    mediaId = mediaId,
                    url = url,
                    width = firstInt(version, "width"),
                    height = firstInt(version, "height"),
                    bandwidth = firstLong(version, "bitrate", "bandwidth"),
                    mimeType = inferMime(url, version.optString("mime_type")),
                    title = title,
                    thumbnail = thumbnail,
                    durationMs = durationMs,
                    sourceLabel = "video_versions",
                    audioUrl = audioUrl,
                )
            }
        }

        DASH_KEYS.forEach { key ->
            obj.optString(key).takeIf { it.contains("<MPD", ignoreCase = true) }
                ?.let { manifest ->
                    collector.addDash(
                        mediaIndex = mediaIndex,
                        mediaId = mediaId,
                        manifest = htmlDecode(manifest),
                        title = title,
                        thumbnail = thumbnail,
                        durationMs = durationMs,
                    )
                }
        }

        obj.optJSONArray("carousel_media")?.let { carousel ->
            for (index in 0 until minOf(carousel.length(), MAX_CAROUSEL_ITEMS)) {
                walkJson(carousel.opt(index), collector, index, depth + 1)
            }
            return
        }
        obj.optJSONObject("edge_sidecar_to_children")
            ?.optJSONArray("edges")
            ?.let { edges ->
                for (index in 0 until minOf(edges.length(), MAX_CAROUSEL_ITEMS)) {
                    walkJson(edges.optJSONObject(index)?.opt("node"), collector, index, depth + 1)
                }
                return
            }

        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key in SKIPPED_RECURSIVE_KEYS) continue
            walkJson(obj.opt(key), collector, mediaIndex, depth + 1)
        }
    }

    private data class MutableItem(
        var mediaId: String? = null,
        var title: String? = null,
        var thumbnail: String? = null,
        var durationMs: Long? = null,
        val variants: MutableList<InstagramMediaVariant> = mutableListOf(),
    )

    private inner class Collector(
        private val mediaHeaders: (String) -> Map<String, String>,
        private val dashHeaders: Map<String, String>,
    ) {
        private val items = linkedMapOf<Int, MutableItem>()
        private var nodes = 0

        fun consumeNode(): Boolean = ++nodes <= MAX_JSON_NODES

        fun addDirect(
            mediaIndex: Int,
            mediaId: String?,
            url: String,
            width: Int?,
            height: Int?,
            bandwidth: Long?,
            mimeType: String?,
            title: String?,
            thumbnail: String?,
            durationMs: Long?,
            sourceLabel: String,
            audioUrl: String? = null,
        ) {
            val normalized = htmlDecode(url).replace("\\u0026", "&")
            if (!isAllowedMediaUrl(normalized)) return
            val normalizedAudio = audioUrl
                ?.let(::htmlDecode)
                ?.replace("\\u0026", "&")
                ?.takeIf(::isAllowedMediaUrl)
            val item = item(mediaIndex, mediaId, title, thumbnail, durationMs)
            val qualityKey = listOf(
                height,
                width,
                bandwidth,
                normalized.substringBefore('?'),
                normalizedAudio?.substringBefore('?'),
            ).joinToString("|")
            item.variants += InstagramMediaVariant(
                url = normalized,
                kind = MediaKind.DIRECT,
                headers = mediaHeaders(normalized),
                audioUrl = normalizedAudio,
                audioHeaders = normalizedAudio?.let(mediaHeaders).orEmpty(),
                width = width,
                height = height,
                bandwidth = bandwidth,
                mimeType = mimeType ?: "video/mp4",
                label = height?.let { "${it}p" } ?: sourceLabel,
                mediaIndex = mediaIndex,
                qualityKey = qualityKey,
            )
        }

        fun addDash(
            mediaIndex: Int,
            mediaId: String?,
            manifest: String,
            title: String?,
            thumbnail: String?,
            durationMs: Long?,
        ) {
            if (manifest.length > MAX_INLINE_DASH_CHARS) return
            val item = item(mediaIndex, mediaId, title, thumbnail, durationMs)
            item.variants += InstagramMediaVariant(
                url = null,
                inlineDashManifest = manifest,
                kind = MediaKind.DASH,
                headers = dashHeaders,
                mimeType = "application/dash+xml",
                label = "DASH",
                mediaIndex = mediaIndex,
                qualityKey = "dash:${manifest.hashCode()}",
            )
        }

        private fun item(
            index: Int,
            mediaId: String?,
            title: String?,
            thumbnail: String?,
            durationMs: Long?,
        ): MutableItem = items.getOrPut(index) { MutableItem() }.apply {
            this.mediaId = this.mediaId ?: mediaId
            this.title = this.title ?: title?.take(MAX_TITLE_CHARS)
            this.thumbnail = this.thumbnail ?: thumbnail
            this.durationMs = this.durationMs ?: durationMs
        }

        fun toItems(): List<InstagramMediaItem> = items.mapNotNull { (index, item) ->
            val variants = item.variants
                .distinctBy { listOf(it.url, it.inlineDashManifest?.hashCode(), it.height, it.bandwidth) }
                .take(MAX_VARIANTS_PER_ITEM)
            if (variants.isEmpty()) return@mapNotNull null
            InstagramMediaItem(
                mediaIndex = index,
                mediaId = item.mediaId,
                title = item.title,
                thumbnailUrl = item.thumbnail,
                durationMs = item.durationMs,
                variants = variants,
            )
        }.sortedBy(InstagramMediaItem::mediaIndex)
    }

    private fun parseJsonValue(value: String): Any? = runCatching {
        JSONTokener(value.trim().trimEnd(';')).nextValue()
    }.getOrNull()

    private fun findJsonStart(value: String, start: Int): Int {
        for (index in start until minOf(value.length, start + MAX_MARKER_SCAN_CHARS)) {
            if (value[index] == '{' || value[index] == '[') return index
        }
        return -1
    }

    private fun extractBalancedJson(value: String, start: Int): Pair<String, Int>? {
        val opening = value.getOrNull(start) ?: return null
        val closing = if (opening == '{') '}' else if (opening == '[') ']' else return null
        var depth = 0
        var inString = false
        var escaped = false
        val limit = minOf(value.length, start + MAX_JSON_DOCUMENT_CHARS)
        for (index in start until limit) {
            val char = value[index]
            if (inString) {
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') inString = false
                continue
            }
            if (char == '"') inString = true
            else if (char == opening) depth++
            else if (char == closing && --depth == 0) {
                return value.substring(start, index + 1) to (index + 1)
            }
        }
        return null
    }

    private fun extractCaption(obj: JSONObject): String? {
        val caption = obj.opt("caption")
        if (caption is String && caption.isNotBlank()) return caption
        if (caption is JSONObject) {
            caption.optString("text").takeIf(String::isNotBlank)?.let { return it }
        }
        val edges = obj.optJSONObject("edge_media_to_caption")?.optJSONArray("edges")
        return edges?.optJSONObject(0)?.optJSONObject("node")?.optString("text")
            ?.takeIf(String::isNotBlank)
    }

    private fun extractThumbnail(obj: JSONObject): String? {
        firstString(obj, "thumbnail_url", "thumbnailUrl", "display_url", "display_src")
            ?.takeIf(::isAllowedImageUrl)?.let { return it }
        val candidates = obj.optJSONObject("image_versions2")?.optJSONArray("candidates")
        for (index in 0 until minOf(candidates?.length() ?: 0, 10)) {
            candidates?.optJSONObject(index)?.optString("url")
                ?.takeIf(::isAllowedImageUrl)
                ?.let { return it }
        }
        return null
    }

    private fun durationMs(obj: JSONObject): Long? {
        firstLong(obj, "duration_ms")?.let { return it }
        firstLong(obj, "video_duration")?.let { value ->
            return if (value < 100_000L) value * 1_000L else value
        }
        obj.optString("duration").takeIf(String::isNotBlank)?.let(::parseIsoDurationMs)
            ?.let { return it }
        return null
    }

    private fun parseIsoDurationMs(value: String): Long? {
        val match = ISO_DURATION.matchEntire(value) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toDoubleOrNull() ?: 0.0
        return ((hours * 3600 + minutes * 60) * 1_000 + seconds * 1_000).toLong()
    }

    private fun firstString(obj: JSONObject, vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        obj.optString(key).takeIf(String::isNotBlank)
    }

    private fun firstInt(obj: JSONObject, vararg keys: String): Int? = keys.firstNotNullOfOrNull { key ->
        obj.optInt(key, -1).takeIf { it > 0 }
    }

    private fun firstLong(obj: JSONObject, vararg keys: String): Long? = keys.firstNotNullOfOrNull { key ->
        obj.optLong(key, -1L).takeIf { it > 0L }
    }

    private fun inferMime(url: String, declared: String?): String = when {
        declared?.startsWith("video/") == true -> declared
        url.substringBefore('?').endsWith(".webm", true) -> "video/webm"
        url.substringBefore('?').endsWith(".mov", true) -> "video/quicktime"
        else -> "video/mp4"
    }

    private fun isAllowedMediaUrl(value: String?): Boolean {
        if (!isAllowedCdnUrl(value)) return false
        val path = runCatching { URI(value).path.orEmpty().lowercase() }.getOrDefault("")
        return IMAGE_EXTENSIONS.none(path::endsWith)
    }

    private fun isAllowedImageUrl(value: String?): Boolean = isAllowedCdnUrl(value)

    private fun isAllowedCdnUrl(value: String?): Boolean {
        if (value.isNullOrBlank() || !value.startsWith("https://", true)) return false
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        if (uri.userInfo != null || uri.port !in setOf(-1, 443)) return false
        val host = uri.host.orEmpty().lowercase()
        return host == "cdninstagram.com" || host.endsWith(".cdninstagram.com") ||
            host == "fbcdn.net" || host.endsWith(".fbcdn.net")
    }

    private fun htmlDecode(value: String): String = value
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("\\/", "/")
        .replace("\\u0026", "&")

    private companion object {
        const val MAX_CLASSIFICATION_CHARS = 200_000
        const val MAX_META_TAGS = 200
        const val MAX_JSON_SCRIPTS = 40
        const val MAX_MARKER_OCCURRENCES = 10
        const val MAX_MARKER_SCAN_CHARS = 2_000
        const val MAX_JSON_DOCUMENT_CHARS = 4_000_000
        const val MAX_JSON_DEPTH = 24
        const val MAX_JSON_NODES = 30_000
        const val MAX_ARRAY_ITEMS = 200
        const val MAX_CAROUSEL_ITEMS = 20
        const val MAX_VARIANTS_PER_ITEM = 24
        const val MAX_INLINE_DASH_CHARS = 2_000_000
        const val MAX_TITLE_CHARS = 180

        val META_TAG = Regex("<meta\\b[^>]*>", setOf(RegexOption.IGNORE_CASE))
        val ATTRIBUTE = Regex("""([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(["'])(.*?)\2""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val SCRIPT_TAG = Regex(
            """<script\b[^>]*type\s*=\s*["'](?:application/ld\+json|application/json)["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val JSON_MARKERS = listOf(
            "window._sharedData",
            "__additionalDataLoaded",
            "xdt_shortcode_media",
            "shortcode_media",
        )
        val AUDIO_URL_KEYS = listOf(
            "audio_url",
            "audioUrl",
            "audio_src",
            "audioSrc",
        )
        val DIRECT_URL_KEYS = listOf(
            "video_url",
            "videoUrl",
            "playback_url",
            "playbackUrl",
            "contentUrl",
            "content_url",
        )
        val DASH_KEYS = listOf("dash_manifest", "video_dash_manifest", "dashManifest")
        val SKIPPED_RECURSIVE_KEYS = DIRECT_URL_KEYS.toSet() + AUDIO_URL_KEYS + DASH_KEYS + setOf("video_versions")
        val ISO_DURATION = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+(?:\\.\\d+)?)S)?", RegexOption.IGNORE_CASE)
        val IMAGE_EXTENSIONS = setOf(
            ".jpg", ".jpeg", ".png", ".webp", ".avif", ".gif", ".heic",
        )
    }
}
