package com.sirketadi.videocep.browser

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Passively mirrors a bounded number of browser-initiated GET requests and
 * reads only a small prefix. WebView's response is never replaced or delayed.
 */
internal object PassiveMediaResponseProbe {
    private val client: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MediaHttpClientFactory.create().newBuilder()
            .readTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
    private val recentUrls = ConcurrentHashMap<String, Long>()
    private val executor = ThreadPoolExecutor(
        PROBE_THREADS,
        PROBE_THREADS,
        30L,
        TimeUnit.SECONDS,
        LinkedBlockingDeque(MAX_QUEUED_PROBES),
        { runnable ->
            Thread(runnable, "VideoCep-media-probe").apply { isDaemon = true }
        },
        ThreadPoolExecutor.DiscardOldestPolicy(),
    )

    fun enqueue(
        url: String,
        pageUrl: String,
        headers: Map<String, String>,
        onDetected: (MediaCandidate) -> Unit,
    ) {
        val now = System.currentTimeMillis()
        val previous = recentUrls.put(url, now)
        if (previous != null && now - previous < DEDUPLICATION_WINDOW_MS) return
        prune(now)

        executor.execute {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("Range", "bytes=0-${MAX_CAPTURE_BYTES - 1}")
                    .apply {
                        MediaRequestHeaders.forDownload(headers).forEach { (name, value) ->
                            if (name.isNotBlank() && value.isNotBlank()) header(name, value)
                        }
                    }
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val body = response.body ?: return@use
                    val source = body.source()
                    source.request(INITIAL_PREFIX_BYTES.toLong())
                    var prefix = source.buffer.clone().readByteArray(
                        minOf(source.buffer.size, INITIAL_PREFIX_BYTES.toLong()),
                    )
                    val resolvedUrl = response.request.url.toString()
                    val reusableHeaders = MediaRequestHeaders.forDownload(headers)
                    EmbeddedMediaUrlExtractor.extractFromText(
                        prefix.toString(Charsets.UTF_8),
                    ).forEach { embeddedUrl ->
                        val embeddedKind = MediaClassifier.classify(embeddedUrl)
                        if (
                            MediaCandidateFilter.shouldAccept(embeddedUrl, embeddedKind) &&
                            MediaCandidateFilter.shouldAcceptPassiveResponse(embeddedUrl, pageUrl)
                        ) {
                            onDetected(
                                MediaCandidate(
                                    url = embeddedUrl,
                                    pageUrl = pageUrl,
                                    kind = embeddedKind,
                                    headers = reusableHeaders,
                                    source = "network-response-embedded",
                                    observedInWebView = true,
                                ),
                            )
                        }
                    }
                    val detected = MediaResponseDetector.detect(
                        url = resolvedUrl,
                        contentType = response.header("Content-Type"),
                        prefix = prefix,
                    ) ?: return@use
                    if (!MediaCandidateFilter.shouldAccept(resolvedUrl, detected.kind)) return@use
                    if (!MediaCandidateFilter.shouldAcceptPassiveResponse(resolvedUrl, pageUrl)) {
                        DebugLogger.log(
                            "PASSIVE_MEDIA_RESPONSE_REJECTED_AMBIENT",
                            "urlHash=${resolvedUrl.hashCode()} | pageHost=${runCatching { java.net.URI(pageUrl).host }.getOrNull().orEmpty()}",
                        )
                        return@use
                    }
                    if (detected.kind in MANIFEST_KINDS) {
                        source.request(MAX_CAPTURE_BYTES.toLong())
                        prefix = source.buffer.clone().readByteArray(
                            minOf(source.buffer.size, MAX_CAPTURE_BYTES.toLong()),
                        )
                        if (isCompleteCapture(response, prefix.size)) {
                            CapturedMediaResponseCache.put(
                                requestUrl = url,
                                resolvedUrl = resolvedUrl,
                                contentType = detected.mimeType ?: response.header("Content-Type"),
                                body = prefix,
                            )
                            DebugLogger.log(
                                "PASSIVE_MANIFEST_CACHED",
                                "urlHash=${resolvedUrl.hashCode()} | bytes=${prefix.size} | kind=${detected.kind}",
                            )
                        }
                    }

                    onDetected(
                        MediaCandidate(
                            url = resolvedUrl,
                            pageUrl = pageUrl,
                            kind = detected.kind,
                            headers = reusableHeaders,
                            mimeType = detected.mimeType,
                            source = "network-response",
                            observedInWebView = true,
                        ),
                    )
                    DebugLogger.logEvent(
                        stage = "PASSIVE_MEDIA_RESPONSE_DETECTED",
                        candidateId = "",
                        url = resolvedUrl,
                        mimeType = detected.mimeType,
                        kind = detected.kind,
                        width = null,
                        height = null,
                        bandwidth = null,
                        reason = "signatureOrContentType=true",
                    )
                }
            }.onFailure { error ->
                DebugLogger.log(
                    "PASSIVE_MEDIA_RESPONSE_PROBE_FAILED",
                    "urlHash=${url.hashCode()} | type=${error.javaClass.simpleName}",
                )
            }
        }
    }

    private fun prune(now: Long) {
        if (recentUrls.size <= MAX_RECENT_URLS) return
        recentUrls.entries.removeIf { now - it.value >= DEDUPLICATION_WINDOW_MS }
    }

    private fun isCompleteCapture(response: okhttp3.Response, capturedBytes: Int): Boolean {
        if (capturedBytes >= MAX_CAPTURE_BYTES) return false
        val contentLength = response.body?.contentLength() ?: -1L
        if (contentLength in 0..MAX_CAPTURE_BYTES.toLong()) return capturedBytes >= contentLength
        val rangeTotal = response.header("Content-Range")
            ?.substringAfterLast('/', "")
            ?.toLongOrNull()
        return rangeTotal == null || rangeTotal <= capturedBytes
    }

    private const val PROBE_THREADS = 2
    private const val MAX_QUEUED_PROBES = 64
    private const val MAX_RECENT_URLS = 512
    private const val INITIAL_PREFIX_BYTES = 64 * 1024
    private const val MAX_CAPTURE_BYTES = CapturedMediaResponseCache.MAX_BODY_BYTES
    private const val PROBE_TIMEOUT_SECONDS = 12L
    private const val DEDUPLICATION_WINDOW_MS = 60_000L
    private val MANIFEST_KINDS = setOf(MediaKind.HLS, MediaKind.DASH)
}
