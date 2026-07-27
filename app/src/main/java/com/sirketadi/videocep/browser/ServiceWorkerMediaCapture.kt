package com.sirketadi.videocep.browser

import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Passively observes service-worker requests and routes every request to at
 * most one browser session. Ambiguous requests are intentionally dropped
 * instead of being broadcast to multiple Facebook tabs.
 */
object ServiceWorkerMediaCapture {
    private data class Registration(
        val sessionId: String,
        @Volatile var pageUrl: String,
        @Volatile var isActive: Boolean,
        val onCandidate: (MediaCandidate) -> Unit,
        val onSubtitle: (MediaSubtitle) -> Unit,
        val requestContextStore: SiteRequestContextStore,
        val facebookContextRegistry: FacebookRequestContextRegistry,
    )

    private val registrations = ConcurrentHashMap<String, Registration>()
    private val installationAttempted = AtomicBoolean(false)
    private val mainHandler by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Handler(Looper.getMainLooper())
    }

    fun installIfSupported() {
        if (!installationAttempted.compareAndSet(false, true)) return
        if (
            !WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) ||
            !WebViewFeature.isFeatureSupported(
                WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST,
            )
        ) {
            DebugLogger.log("SERVICE_WORKER_CAPTURE_UNAVAILABLE", "featureUnsupported=true")
            return
        }

        try {
            ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(
                object : ServiceWorkerClientCompat() {
                    override fun shouldInterceptRequest(
                        request: WebResourceRequest,
                    ): WebResourceResponse? {
                        observe(request)
                        return null
                    }
                },
            )
            DebugLogger.log("SERVICE_WORKER_CAPTURE_INSTALLED", "mode=passive")
        } catch (error: RuntimeException) {
            installationAttempted.set(false)
            DebugLogger.log(
                "SERVICE_WORKER_CAPTURE_INSTALL_FAILED",
                "type=${error.javaClass.simpleName}",
            )
        }
    }

    fun register(
        sessionId: String,
        pageUrl: String,
        isActive: Boolean,
        onCandidate: (MediaCandidate) -> Unit,
        onSubtitle: (MediaSubtitle) -> Unit,
        requestContextStore: SiteRequestContextStore,
        facebookContextRegistry: FacebookRequestContextRegistry,
    ) {
        registrations[sessionId] = Registration(
            sessionId = sessionId,
            pageUrl = pageUrl,
            isActive = isActive,
            onCandidate = onCandidate,
            onSubtitle = onSubtitle,
            requestContextStore = requestContextStore,
            facebookContextRegistry = facebookContextRegistry,
        )
    }

    fun updatePageUrl(sessionId: String, pageUrl: String) {
        registrations[sessionId]?.pageUrl = pageUrl
    }

    fun updateIsActive(sessionId: String, isActive: Boolean) {
        registrations[sessionId]?.isActive = isActive
    }

    fun unregister(sessionId: String) {
        registrations.remove(sessionId)
    }

    private fun observe(request: WebResourceRequest) {
        if (request.isForMainFrame) return
        val requestUrl = request.url.toString()
        if (!requestUrl.startsWith("http", ignoreCase = true)) return
        val referer = request.requestHeaders.entries
            .firstOrNull { it.key.equals("referer", ignoreCase = true) }
            ?.value
        val registration = selectRegistration(requestUrl, referer) ?: return

        val headers = request.requestHeaders.filterKeys {
            it.lowercase() in SAFE_HEADER_NAMES || it.startsWith("x-", true)
        }
        registration.requestContextStore.observe(
            pageUrl = registration.pageUrl,
            requestUrl = requestUrl,
            headers = headers,
        )
        val pageUrl = referer ?: registration.pageUrl
        val contextualHeaders = registration.requestContextStore.enrich(
            pageUrl = pageUrl,
            mediaUrl = requestUrl,
            captured = headers,
        )
        val context = registration.facebookContextRegistry.resolve(
            requestUrl = requestUrl,
            referer = referer,
        )
        val subtitleMimeType = subtitleMimeType(requestUrl)
        val kind = if (subtitleMimeType == null) {
            MediaClassifier.classify(requestUrl)
        } else {
            MediaKind.UNKNOWN
        }

        if (
            subtitleMimeType == null &&
            (kind == MediaKind.UNKNOWN || !MediaCandidateFilter.shouldAccept(requestUrl, kind))
        ) {
            if (
                MediaResponseDetector.shouldProbe(
                    url = requestUrl,
                    pageUrl = pageUrl,
                    method = request.method,
                    isMainFrame = false,
                    headers = request.requestHeaders,
                )
            ) {
                PassiveMediaResponseProbe.enqueue(
                    url = requestUrl,
                    pageUrl = pageUrl,
                    headers = contextualHeaders,
                ) { candidate ->
                    val latestContext = registration.facebookContextRegistry.resolve(
                        requestUrl = candidate.url,
                        referer = pageUrl,
                    ) ?: context
                    val enriched = candidate.copy(
                        mediaContextId = candidate.mediaContextId
                            ?: latestContext?.mediaContextId,
                        platformMediaId = candidate.platformMediaId
                            ?: latestContext?.platformMediaId
                            ?: registration.requestContextStore
                                .getPlatformMediaId(pageUrl, requestUrl),
                        postId = candidate.postId ?: latestContext?.postId,
                        permalink = candidate.permalink ?: latestContext?.permalink,
                        requestGroupId = candidate.requestGroupId
                            ?: latestContext?.requestGroupId,
                    )
                    mainHandler.post {
                        if (registrations[registration.sessionId] === registration) {
                            registration.onCandidate(enriched)
                        }
                    }
                }
            }
            return
        }

        mainHandler.post {
            if (registrations[registration.sessionId] !== registration) return@post
            if (subtitleMimeType != null) {
                registration.onSubtitle(
                    MediaSubtitle(
                        url = requestUrl,
                        label = "Altyazı",
                        mimeType = subtitleMimeType,
                        headers = contextualHeaders,
                    ),
                )
            } else {
                registration.onCandidate(
                    MediaCandidate(
                        url = requestUrl,
                        pageUrl = pageUrl,
                        kind = kind,
                        headers = contextualHeaders,
                        source = "service-worker",
                        observedInWebView = true,
                        mediaContextId = context?.mediaContextId,
                        platformMediaId = context?.platformMediaId
                            ?: registration.requestContextStore
                                .getPlatformMediaId(pageUrl, requestUrl),
                        postId = context?.postId,
                        permalink = context?.permalink,
                        requestGroupId = context?.requestGroupId,
                    ),
                )
            }
        }
    }

    private fun selectRegistration(
        requestUrl: String,
        referer: String?,
    ): Registration? {
        val snapshot = registrations.values.toList()
        if (snapshot.isEmpty()) return null

        val exactContext = snapshot.filter {
            it.facebookContextRegistry.resolve(
                requestUrl = requestUrl,
                referer = referer,
            ) != null
        }
        if (exactContext.size == 1) return exactContext.single()
        if (exactContext.size > 1) {
            return exactContext.singleOrNull(Registration::isActive)
        }

        val selectedId = ServiceWorkerRequestRouter.selectSessionId(
            requestUrl = requestUrl,
            referer = referer,
            pageUrls = snapshot.associate { it.sessionId to it.pageUrl },
            activeSessions = snapshot.filter(Registration::isActive)
                .mapTo(mutableSetOf(), Registration::sessionId),
        ) ?: return null
        return registrations[selectedId]
    }

    private fun subtitleMimeType(url: String): String? = when {
        url.substringBefore('?').endsWith(".vtt", true) -> "text/vtt"
        url.substringBefore('?').endsWith(".srt", true) -> "application/x-subrip"
        else -> null
    }

    private val SAFE_HEADER_NAMES = setOf(
        "accept",
        "accept-language",
        "authorization",
        "origin",
        "range",
        "referer",
        "sec-ch-ua",
        "sec-ch-ua-mobile",
        "sec-ch-ua-platform",
        "sec-fetch-dest",
        "sec-fetch-mode",
        "sec-fetch-site",
        "user-agent",
    )
}
