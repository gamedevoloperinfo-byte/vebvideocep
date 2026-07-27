package com.sirketadi.videocep.browser

import android.webkit.JavascriptInterface
import org.json.JSONObject

class MediaJavascriptBridge(
    private val pageUrlProvider: () -> String,
    private val onCandidate: (MediaCandidate) -> Unit,
    private val onSubtitle: (MediaSubtitle) -> Unit,
    private val onFacebookVideoDownloadRequested: (FacebookFabRequest) -> Unit,
    private val onFacebookDashManifest: (FacebookInlineDashPayload) -> Unit,
    private val onActiveSession: (ActiveVideoSession) -> Unit = {},
    private val onDownloadSessionRequested: (String) -> Unit = {},
) {
    @JavascriptInterface
    fun reportCandidate(payload: String) {
        if (payload.length > MAX_CANDIDATE_PAYLOAD_LENGTH) return
        runCatching {
            val json = JSONObject(payload)
            val rawUrl = json.optString("url")
            if (!isAllowedUrl(rawUrl)) return
            val url = MediaUrlNormalizer.normalize(rawUrl)
            val uri = runCatching { java.net.URI(rawUrl) }.getOrNull()
            val queryMime = uri?.rawQuery?.split('&')
                ?.firstOrNull { it.startsWith("mime=", true) }
                ?.substringAfter('=')
                ?.let { java.net.URLDecoder.decode(it, "UTF-8") }
            val explicitMime = json.optString("mime").takeIf(String::isNotBlank)
                ?: queryMime
                ?: ""
            val kind = MediaClassifier.classify(url, explicitMime)
            val source = json.optString("source").lowercase()
            val width = json.optInt("width").takeIf { it > 0 }
            val height = json.optInt("height").takeIf { it > 0 }
            val status = json.optInt("status")
            val headers = json.optJSONObject("headers")
                ?.let { headerJson ->
                    headerJson.keys().asSequence()
                        .filter { name -> isAllowedHeader(name) }
                        .associateWith { name -> headerJson.optString(name) }
                        .filterValues { it.isNotBlank() && it.length <= MAX_HEADER_VALUE_LENGTH }
                }
                .orEmpty()
            val mediaEvidence = width != null || height != null || source in MEDIA_SOURCES
            val successfulResponse = source.endsWith("-response") && status in 200..299
            if (kind == MediaKind.UNKNOWN && !mediaEvidence) return
            if (!MediaCandidateFilter.shouldAccept(url, kind)) return
            val reportedPageUrl = json.optString("pageUrl").takeIf(::isHttpUrl)
            val candidateId = java.util.UUID.randomUUID().toString()
            val candidate = MediaCandidate(
                id = candidateId,
                url = url,
                pageUrl = reportedPageUrl ?: pageUrlProvider(),
                kind = kind,
                headers = headers,
                label = json.optString("label").takeIf(String::isNotBlank),
                width = width,
                height = height,
                mimeType = explicitMime.takeIf(String::isNotBlank),
                source = source,
                observedInWebView = width != null || height != null || successfulResponse,
                playbackSessionId = json.optString("playbackSessionId")
                    .takeIf(String::isNotBlank),
                mediaContextId = json.optString("mediaContextId")
                    .takeIf(String::isNotBlank),
                platformMediaId = json.optString("platformMediaId")
                    .takeIf(String::isNotBlank),
                domVideoId = json.optString("domVideoId")
                    .takeIf(String::isNotBlank),
                postId = json.optString("postId").takeIf(String::isNotBlank),
                permalink = json.optString("permalink").takeIf(String::isNotBlank),
                requestGroupId = json.optString("requestGroupId")
                    .takeIf(String::isNotBlank),
            )
            DebugLogger.logEvent(
                stage = "JS_BRIDGE",
                candidateId = candidateId,
                url = url,
                mimeType = explicitMime,
                kind = kind,
                width = width,
                height = height,
                bandwidth = null,
                reason = "Source: $source | Status: $status",
            )
            onCandidate(candidate)
        }.onFailure { error ->
            DebugLogger.log(
                "JS_CANDIDATE_PAYLOAD_REJECTED",
                "type=${error.javaClass.simpleName}",
            )
        }
    }

    @JavascriptInterface
    fun reportFacebookDashManifest(payloadJson: String) {
        if (payloadJson.length > MAX_DASH_PAYLOAD_LENGTH) return
        runCatching {
            val json = JSONObject(payloadJson)
            val manifest = json.optString("manifest")
            require(manifest.length <= MAX_INLINE_DASH_LENGTH)
            require(manifest.contains("<MPD", ignoreCase = true))
            FacebookInlineDashPayload(
                manifest = manifest,
                mediaContextId = json.optString("mediaContextId")
                    .takeIf(String::isNotBlank),
                platformMediaId = json.optString("platformMediaId")
                    .takeIf(String::isNotBlank),
                postId = json.optString("postId").takeIf(String::isNotBlank),
                permalink = json.optString("permalink").takeIf(String::isNotBlank),
                requestGroupId = json.optString("requestGroupId")
                    .takeIf(String::isNotBlank),
                pageUrl = json.optString("pageUrl")
                    .takeIf(::isHttpUrl)
                    ?: pageUrlProvider(),
                reportedAt = json.optLong("reportedAt", System.currentTimeMillis()),
            )
        }.onSuccess(onFacebookDashManifest)
            .onFailure { error ->
                DebugLogger.log(
                    "FACEBOOK_DASH_PAYLOAD_REJECTED",
                    "type=${error.javaClass.simpleName}",
                )
            }
    }

    @JavascriptInterface
    fun reportSubtitle(payload: String) {
        if (payload.length > MAX_CANDIDATE_PAYLOAD_LENGTH) return
        runCatching {
            val json = JSONObject(payload)
            val url = json.optString("url")
            if (!isHttpUrl(url)) return
            val headers = json.optJSONObject("headers")
                ?.let { headerJson ->
                    headerJson.keys().asSequence()
                        .filter(::isAllowedHeader)
                        .associateWith(headerJson::optString)
                        .filterValues { it.isNotBlank() && it.length <= MAX_HEADER_VALUE_LENGTH }
                }
                .orEmpty()
            val mime = json.optString("mime").lowercase().let { value ->
                when {
                    value.contains("subrip") || url.substringBefore('?').endsWith(".srt", true) ->
                        "application/x-subrip"
                    else -> "text/vtt"
                }
            }
            val language = json.optString("language").takeIf(String::isNotBlank)
            onSubtitle(
                MediaSubtitle(
                    url = url,
                    label = json.optString("label").takeIf(String::isNotBlank)
                        ?: language
                        ?: "Altyazı",
                    language = language,
                    mimeType = mime,
                    headers = headers,
                    isDefault = json.optBoolean("default"),
                ),
            )
        }
    }

    @JavascriptInterface
    fun reportLog(stage: String, message: String) {
        if (stage.length > MAX_LOG_STAGE_LENGTH || message.length > MAX_LOG_MESSAGE_LENGTH) return
        runCatching {
            android.util.Log.d("VideoCep-Debug", "Stage: [$stage] | $message")
            DebugLogger.log(stage, message)
            if (stage == "ACTIVE_VIDEO_SESSION") {
                val json = JSONObject(message)
                onActiveSession(
                    ActiveVideoSession(
                        playbackSessionId = json.getString("playbackSessionId"),
                        videoId = json.optString("videoId").takeIf(String::isNotBlank),
                        visible = json.optBoolean("visible", true),
                        event = json.optString("event"),
                        time = json.optLong("time", System.currentTimeMillis()),
                    ),
                )
            }
        }
    }

    @JavascriptInterface
    fun reportTelemetry(payload: String) {
        if (payload.length > MAX_TELEMETRY_PAYLOAD_LENGTH) return
        runCatching {
            android.util.Log.d("VideoCep-Perf", "JS_PERF_SUMMARY: $payload")
            DebugLogger.logEvent(
                stage = "JS_PERF_SUMMARY",
                candidateId = "",
                url = "",
                mimeType = "",
                kind = MediaKind.UNKNOWN,
                width = null,
                height = null,
                bandwidth = null,
                reason = payload,
            )
        }
    }

    @JavascriptInterface
    fun requestDownloadForSession(payload: String) {
        if (payload.length > MAX_SESSION_REQUEST_LENGTH) return
        runCatching {
            val playbackSessionId = JSONObject(payload)
                .optString("playbackSessionId")
                .takeIf(String::isNotBlank)
                ?: return
            onDownloadSessionRequested(playbackSessionId)
            DebugLogger.log(
                "VIDEO_DOWNLOAD_SESSION_REQUESTED",
                "playbackSessionId=$playbackSessionId",
            )
        }
    }

    @JavascriptInterface
    fun requestDownloadForFacebookVideo(payloadJson: String) {
        if (payloadJson.length > MAX_FACEBOOK_PAYLOAD_LENGTH) return
        runCatching {
            val json = JSONObject(payloadJson)
            val contextId = json.optString("contextId").trim()
            require(contextId.isNotEmpty())
            FacebookFabRequest(
                contextId = contextId,
                playbackSessionId = json.optString("playbackSessionId")
                    .takeIf(String::isNotBlank),
                domVideoId = json.optString("domVideoId").takeIf(String::isNotBlank),
                platformMediaId = json.optString("platformMediaId")
                    .takeIf(String::isNotBlank),
                postId = json.optString("postId").takeIf(String::isNotBlank),
                permalink = json.optString("permalink").takeIf(String::isNotBlank),
                sourceFingerprint = json.optString("sourceFingerprint")
                    .takeIf(String::isNotBlank),
                containerFingerprint = json.optString("containerFingerprint")
                    .takeIf(String::isNotBlank),
                requestGroupId = json.optString("requestGroupId")
                    .takeIf(String::isNotBlank),
                elementGeneration = json.optLong("elementGeneration")
                    .takeIf { json.has("elementGeneration") },
                pageUrl = json.optString("pageUrl").takeIf(::isHttpUrl),
                clickedAt = json.optLong("clickedAt", System.currentTimeMillis()),
            )
        }.onSuccess { request ->
            onFacebookVideoDownloadRequested(request)
            DebugLogger.log(
                "FACEBOOK_VIDEO_DOWNLOAD_REQUESTED",
                "contextId=${request.contextId} | platformId=${request.platformMediaId.orEmpty()}",
            )
        }.onFailure { error ->
            DebugLogger.log(
                "FACEBOOK_FAB_PAYLOAD_REJECTED",
                "type=${error.javaClass.simpleName}",
            )
        }
    }

    private fun isAllowedUrl(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("blob:", ignoreCase = true)

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("http://", ignoreCase = true)

    private fun isAllowedHeader(name: String): Boolean {
        val normalized = name.lowercase()
        return normalized in SAFE_HEADER_NAMES || normalized.startsWith("x-")
    }

    private companion object {
        val MEDIA_SOURCES = setOf("audio", "player-config", "source", "video")
        val SAFE_HEADER_NAMES = setOf(
            "accept", "accept-language", "authorization", "origin", "referer",
        )
        const val MAX_HEADER_VALUE_LENGTH = 8 * 1024
        const val MAX_CANDIDATE_PAYLOAD_LENGTH = 128 * 1024
        const val MAX_FACEBOOK_PAYLOAD_LENGTH = 32 * 1024
        const val MAX_SESSION_REQUEST_LENGTH = 8 * 1024
        const val MAX_LOG_STAGE_LENGTH = 128
        const val MAX_LOG_MESSAGE_LENGTH = 64 * 1024
        const val MAX_TELEMETRY_PAYLOAD_LENGTH = 64 * 1024
        const val MAX_INLINE_DASH_LENGTH = 2_000_000
        const val MAX_DASH_PAYLOAD_LENGTH = MAX_INLINE_DASH_LENGTH + 64 * 1024
    }
}
