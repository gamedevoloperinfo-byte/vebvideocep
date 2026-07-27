package com.sirketadi.videocep.browser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class NetworkMediaResolver(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {
    suspend fun resolve(candidate: MediaCandidate): ResolveResult = withContext(Dispatchers.IO) {
        DebugLogger.logEvent(
            stage = "RESOLVER_ENTRY",
            candidateId = candidate.id,
            url = candidate.url,
            mimeType = candidate.mimeType,
            kind = candidate.kind,
            width = candidate.width,
            height = candidate.height,
            bandwidth = null,
            reason = "ObservedInWebView: ${candidate.observedInWebView}"
        )
        if (candidate.kind == MediaKind.BLOB) {
            return@withContext ResolveResult.Unsupported("Blob kaynağının ağ adresi henüz bulunamadı")
        }
        if (!MediaCandidateFilter.shouldAccept(candidate.url, candidate.kind)) {
            return@withContext ResolveResult.Unsupported("Medya adayı filtrelendi")
        }
        
        val cacheKey = buildCacheKey(candidate)
        val cached = resultCache.get(cacheKey)
        if (cached != null) {
            if (System.currentTimeMillis() < cached.expireAt) {
                DebugLogger.logEvent(
                    stage = "RESOLVER_CACHE_HIT",
                    candidateId = candidate.id,
                    url = candidate.url,
                    mimeType = candidate.mimeType,
                    kind = candidate.kind,
                    width = null, height = null, bandwidth = null,
                    reason = "CacheKey: $cacheKey"
                )
                return@withContext cached.result
            } else {
                DebugLogger.logEvent(
                    stage = "RESOLVER_CACHE_EXPIRED",
                    candidateId = candidate.id,
                    url = candidate.url,
                    mimeType = candidate.mimeType,
                    kind = candidate.kind,
                    width = null, height = null, bandwidth = null,
                    reason = "CacheKey: $cacheKey"
                )
                resultCache.remove(cacheKey)
            }
        } else {
            DebugLogger.logEvent(
                stage = "RESOLVER_CACHE_MISS",
                candidateId = candidate.id,
                url = candidate.url,
                mimeType = candidate.mimeType,
                kind = candidate.kind,
                width = null, height = null, bandwidth = null,
                reason = "CacheKey: $cacheKey"
            )
        }

        val reusableHeaders = MediaRequestHeaders.forDownload(candidate.headers)
        if (
            candidate.observedInWebView &&
            (candidate.kind == MediaKind.DIRECT ||
                (candidate.kind == MediaKind.UNKNOWN && (candidate.width != null || candidate.height != null)))
        ) {
            return@withContext ResolveResult.Resolved(
                listOf(observedVariant(candidate.copy(headers = reusableHeaders), MediaKind.DIRECT)),
            )
        }
        if (candidate.url.startsWith("data:")) {
            return@withContext ResolveResult.Resolved(
                listOf(observedVariant(candidate.copy(headers = reusableHeaders), candidate.kind))
            )
        }

        CapturedMediaResponseCache.get(candidate.url)?.let { captured ->
            val detected = MediaResponseDetector.detect(
                url = captured.resolvedUrl,
                contentType = captured.contentType,
                prefix = captured.body,
            )
            val capturedKind = detected?.kind ?: candidate.kind
            val capturedResult = when (capturedKind) {
                MediaKind.HLS -> resolveHls(
                    candidate = candidate,
                    resolvedUrl = captured.resolvedUrl,
                    body = captured.body.toString(Charsets.UTF_8),
                    headers = reusableHeaders,
                )
                MediaKind.DASH -> resolveDash(
                    candidate = candidate,
                    resolvedUrl = captured.resolvedUrl,
                    body = captured.body.toString(Charsets.UTF_8),
                    headers = reusableHeaders,
                )
                else -> null
            }
            if (capturedResult != null) {
                resultCache[cacheKey] = CacheEntry(capturedResult, System.currentTimeMillis() + 60_000L)
                DebugLogger.logEvent(
                    stage = "RESOLVER_CAPTURE_CACHE_HIT",
                    candidateId = candidate.id,
                    url = candidate.url,
                    mimeType = detected?.mimeType ?: captured.contentType,
                    kind = capturedKind,
                    width = null,
                    height = null,
                    bandwidth = null,
                    reason = "bytes=${captured.body.size}",
                )
                return@withContext capturedResult
            }
        }

        val request = Request.Builder().url(candidate.url).apply {
            reusableHeaders.forEach { (name, value) ->
                if (name.isNotBlank() && value.isNotBlank()) header(name, value)
            }
        }.build()

        runCatching {
            executeWithCompatibility(request, candidate.kind).use { response ->
                if (!response.isSuccessful) {
                    if (
                        response.code == 403 && candidate.observedInWebView &&
                        candidate.kind in setOf(MediaKind.HLS, MediaKind.DASH)
                    ) {
                        return@use ResolveResult.Resolved(
                            listOf(
                                observedVariant(
                                    candidate.copy(headers = reusableHeaders),
                                    candidate.kind,
                                ),
                            ),
                        )
                    }
                    return@use ResolveResult.Failed("HTTP " + response.code)
                }
                val resolvedUrl = response.request.url.toString()
                if (!MediaCandidateFilter.shouldAccept(resolvedUrl, candidate.kind)) {
                    return@use ResolveResult.Unsupported("Yönlendirilen adres filtrelendi")
                }
                var contentType = response.header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.lowercase()
                    .orEmpty()

                val bodyPeek = if (
                    MediaClassifier.classify(resolvedUrl, contentType) == MediaKind.UNKNOWN ||
                    contentType.startsWith("text/") ||
                    contentType.contains("json") ||
                    contentType.contains("xml")
                ) {
                    runCatching { response.peekBody(MAX_MANIFEST_BYTES).bytes() }
                        .getOrDefault(ByteArray(0))
                } else {
                    ByteArray(0)
                }
                val detectedResponse = MediaResponseDetector.detect(
                    url = resolvedUrl,
                    contentType = contentType,
                    prefix = bodyPeek,
                )
                if (detectedResponse != null) {
                    contentType = detectedResponse.mimeType.orEmpty()
                } else if (
                    contentType.startsWith("text/html") ||
                    contentType.contains("json")
                ) {
                        return@use ResolveResult.Unsupported("Medya yerine web yanıtı döndü")
                }
                val responseKind = MediaClassifier.classify(resolvedUrl, contentType)
                val kind = when {
                    responseKind != MediaKind.UNKNOWN -> responseKind
                    candidate.kind != MediaKind.UNKNOWN -> candidate.kind
                    else -> MediaKind.UNKNOWN
                }
                when (kind) {
                    MediaKind.HLS -> {
                        val body = response.peekBody(MAX_MANIFEST_BYTES).string()
                        resolveHls(candidate, resolvedUrl, body, reusableHeaders)
                    }
                    MediaKind.DASH -> {
                        val body = response.peekBody(MAX_MANIFEST_BYTES).string()
                        resolveDash(candidate, resolvedUrl, body, reusableHeaders)
                    }
                    MediaKind.DIRECT -> {
                        val totalBytes = response.header("Content-Range")
                            ?.substringAfterLast('/', "")
                            ?.toLongOrNull()
                            ?: response.body?.contentLength()?.takeIf { it >= 0 }
                        if (totalBytes != null && totalBytes in 0 until MIN_DIRECT_MEDIA_BYTES) {
                            ResolveResult.Unsupported("Medya yanıtı çok küçük")
                        } else {
                            val title = candidate.label
                                ?: candidate.height?.let { it.toString() + "p" }
                                ?: "Orijinal"
                            val resolved = ResolveResult.Resolved(
                                listOf(
                                    MediaVariant(
                                        id = candidate.id,
                                        url = resolvedUrl,
                                        pageUrl = candidate.pageUrl,
                                        title = title,
                                        kind = MediaKind.DIRECT,
                                        headers = reusableHeaders,
                                        width = candidate.width,
                                        height = candidate.height,
                                        bandwidth = totalBytes,
                                        mimeType = candidate.mimeType?.takeIf { it.startsWith("audio/") } ?: contentType.ifBlank { null },
                                        playbackSessionId = candidate.playbackSessionId,
                                        capability = MediaCapability(
                                            mediaKind = MediaKind.DIRECT,
                                            hasAudio = candidate.mimeType?.startsWith("audio/") == true || contentType.startsWith("audio/"),
                                            hasVideo = candidate.mimeType?.startsWith("audio/") != true && !contentType.startsWith("audio/"),
                                            estimatedSizeKnown = totalBytes != null,
                                            requiresCookie = reusableHeaders.containsKey("Cookie"),
                                            requiresReferer = reusableHeaders.containsKey("Referer"),
                                            requiresOrigin = reusableHeaders.containsKey("Origin"),
                                            resumable = response.header("Accept-Ranges") == "bytes" || totalBytes == null, // direct downloads might be resumable
                                        )
                                    ),
                                ),
                            )
                            DebugLogger.logEvent(
                                stage = "RESOLVED_DIRECT",
                                candidateId = candidate.id,
                                url = resolvedUrl,
                                mimeType = candidate.mimeType?.takeIf { it.startsWith("audio/") } ?: contentType.ifBlank { null },
                                kind = MediaKind.DIRECT,
                                width = candidate.width,
                                height = candidate.height,
                                bandwidth = totalBytes,
                                reason = "Resolved via HTTP HEAD"
                            )
                            resolved
                        }
                    }
                    else -> ResolveResult.Unsupported("Desteklenen bir medya yanıtı bulunamadı")
                }
            }
        }.onSuccess {
                val ttl = if (it is ResolveResult.Resolved) 60_000L else 30_000L
                resultCache.put(cacheKey, CacheEntry(it, System.currentTimeMillis() + ttl))
                DebugLogger.logEvent(
                    stage = "RESOLVER_FINISHED",
                    candidateId = candidate.id,
                    url = candidate.url,
                    mimeType = candidate.mimeType,
                    kind = candidate.kind,
                    width = null, height = null, bandwidth = null,
                    reason = "Result: ${it.javaClass.simpleName}"
                )
            }.getOrElse {
                DebugLogger.logEvent(
                    stage = "RESOLVER_FAILED",
                    candidateId = candidate.id,
                    url = candidate.url,
                    mimeType = candidate.mimeType,
                    kind = candidate.kind,
                    width = null,
                    height = null,
                    bandwidth = null,
                    reason = "type=${it.javaClass.simpleName}; message=${it.message?.take(160).orEmpty()}",
                )
                val result = ResolveResult.Failed(it.message ?: "Çözümleme başarısız")
                resultCache.put(cacheKey, CacheEntry(result, System.currentTimeMillis() + 15_000L))
                result
            }
    }

    private fun resolveHls(
        candidate: MediaCandidate,
        resolvedUrl: String,
        body: String,
        headers: Map<String, String>,
    ): ResolveResult = HlsManifestParser.parse(resolvedUrl, body, headers).let {
        when {
            it.protectedContent -> ResolveResult.ProtectedContent(it.drmType, it.drmReason)
            it.liveContent -> ResolveResult.Unsupported("Canlı HLS akışı indirilemez")
            it.variants.isEmpty() -> ResolveResult.Unsupported("Geçersiz HLS yanıtı")
            else -> {
                val viableVariants = it.variants.filter { variant ->
                    MediaCandidateFilter.isViableVariant(variant.height)
                }
                if (viableVariants.isEmpty()) {
                    ResolveResult.Unsupported("Tüm HLS varyantları çok düşük çözünürlüklü")
                } else {
                    ResolveResult.Resolved(
                        viableVariants.map { variant ->
                            variant.copy(
                                playbackSessionId = candidate.playbackSessionId,
                                timestamp = candidate.timestamp,
                                pageUrl = candidate.pageUrl,
                                capability = MediaCapability(
                                    mediaKind = MediaKind.HLS,
                                    hasSubtitles = variant.subtitles.isNotEmpty(),
                                    isLive = false,
                                    requiresCookie = headers.containsHeader("Cookie"),
                                    requiresReferer = headers.containsHeader("Referer"),
                                    requiresOrigin = headers.containsHeader("Origin"),
                                    resumable = true,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }

    private fun resolveDash(
        candidate: MediaCandidate,
        resolvedUrl: String,
        body: String,
        headers: Map<String, String>,
    ): ResolveResult = DashManifestParser.parse(resolvedUrl, body, headers).let {
        when {
            it.protectedContent -> ResolveResult.ProtectedContent(it.drmType, it.drmReason)
            it.variants.isEmpty() -> ResolveResult.Unsupported("Geçersiz DASH yanıtı")
            it.dynamicContent -> ResolveResult.Unsupported("Canlı DASH akışı indirilemez")
            else -> {
                val viableVariants = it.variants.filter { variant ->
                    MediaCandidateFilter.isViableVariant(variant.height)
                }
                if (viableVariants.isEmpty()) {
                    ResolveResult.Unsupported("Tüm DASH varyantları çok düşük çözünürlüklü")
                } else {
                    ResolveResult.Resolved(
                        viableVariants.map { variant ->
                            variant.copy(
                                playbackSessionId = candidate.playbackSessionId,
                                timestamp = candidate.timestamp,
                                pageUrl = candidate.pageUrl,
                                capability = MediaCapability(
                                    mediaKind = MediaKind.DASH,
                                    isLive = false,
                                    requiresCookie = headers.containsHeader("Cookie"),
                                    requiresReferer = headers.containsHeader("Referer"),
                                    requiresOrigin = headers.containsHeader("Origin"),
                                    resumable = true,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }

    private fun Map<String, String>.containsHeader(name: String): Boolean =
        keys.any { it.equals(name, ignoreCase = true) }

    private fun executeWithCompatibility(request: Request, kind: MediaKind): okhttp3.Response {
        var response = client.newCall(request).execute()
        if (response.code == 403 && request.header("Origin") != null) {
            response.close()
            response = client.newCall(request.newBuilder().removeHeader("Origin").build()).execute()
        }
        if (response.code == 403 && kind == MediaKind.DIRECT && request.header("Range") == null) {
            response.close()
            response = client.newCall(
                request.newBuilder().header("Range", "bytes=0-").build(),
            ).execute()
        }
        return response
    }

    private fun observedVariant(candidate: MediaCandidate, kind: MediaKind) = MediaVariant(
        id = candidate.id,
        url = candidate.url,
        pageUrl = candidate.pageUrl,
        title = candidate.label
            ?: candidate.height?.let { it.toString() + "p" }
            ?: "Orijinal",
        kind = kind,
        headers = candidate.headers,
        width = candidate.width,
        height = candidate.height,
        mimeType = candidate.mimeType,
        source = candidate.source,
        playbackSessionId = candidate.playbackSessionId,
        capability = MediaCapability(
            mediaKind = kind,
            hasAudio = candidate.mimeType?.startsWith("audio/", ignoreCase = true) == true,
            hasVideo = candidate.mimeType?.startsWith("audio/", ignoreCase = true) != true,
            requiresCookie = candidate.headers.keys.any { it.equals("Cookie", ignoreCase = true) },
            requiresReferer = candidate.headers.keys.any { it.equals("Referer", ignoreCase = true) },
            requiresOrigin = candidate.headers.keys.any { it.equals("Origin", ignoreCase = true) },
        ),
    )

    private companion object {
        const val MAX_MANIFEST_BYTES = 2L * 1024L * 1024L
        const val MIN_DIRECT_MEDIA_BYTES = 50L * 1024L
        
        private data class CacheEntry(val result: ResolveResult, val expireAt: Long)
        private val resultCache = java.util.Collections.synchronizedMap(
            object : java.util.LinkedHashMap<String, CacheEntry>(200, 0.75f, true) {
                override fun removeEldestEntry(eldest: Map.Entry<String, CacheEntry>): Boolean {
                    return size > 200
                }
            }
        )

        private fun buildCacheKey(candidate: MediaCandidate): String {
            val requestContext = candidate.headers.entries
                .filter { (name, _) ->
                    name.equals("Authorization", ignoreCase = true) ||
                        name.equals("Cookie", ignoreCase = true) ||
                        name.equals("Origin", ignoreCase = true) ||
                        name.equals("Referer", ignoreCase = true)
                }
                .sortedBy { it.key.lowercase() }
                .joinToString("\n") { "${it.key.lowercase()}:${it.value}" }
            val input = "${candidate.url}\n${candidate.kind}\n$requestContext"
            return MessageDigest.getInstance("SHA-256")
                .digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }
    }
}
