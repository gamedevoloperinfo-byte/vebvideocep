package com.sirketadi.videocep.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.SafeBrowsingResponse
import android.webkit.HttpAuthHandler
import android.os.Message
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class MediaWebViewClient(
    private val delegate: BrowserClientDelegate
) : WebViewClient() {
    @Volatile
    private var activePageUrl: String = ""
    @Volatile
    private var desktopFallbackRequested = false
    @Volatile
    private var visualProbeGeneration = 0L
    @Volatile
    private var visualStateGeneration = 0L
    private val responseProbeCount = AtomicInteger(0)
    private val responseProbeUrls = ConcurrentHashMap.newKeySet<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var pendingHttpUpgradeOriginal: String? = null
    @Volatile
    private var visualReadyUrl: String = ""
    @Volatile
    private var compatibilityValidatedUrl: String = ""

    private fun preparedInjectionScript(): String = delegate.injectionScript
        .replace("__BRIDGE_NAME__", delegate.bridgeName)
        .replace("__IS_DEBUG__", com.sirketadi.videocep.BuildConfig.DEBUG.toString())
        .replace(
            "__CAPTURE_DOM__",
            delegate.captureLayerEnabled(BrowserCaptureLayer.DOM_MEDIA).toString(),
        )
        .replace(
            "__CAPTURE_FETCH_XHR__",
            delegate.captureLayerEnabled(BrowserCaptureLayer.FETCH_XHR).toString(),
        )
        .replace(
            "__FACEBOOK_CONTEXT__",
            delegate.captureLayerEnabled(BrowserCaptureLayer.FACEBOOK_CONTEXT).toString(),
        )


    private fun isSensitiveInstagramPage(url: String): Boolean {
        val normalized = url.lowercase()
        val instagram = normalized.startsWith("https://instagram.com/") ||
            normalized.startsWith("https://www.instagram.com/") ||
            normalized.startsWith("https://m.instagram.com/")
        if (!instagram) return false
        return normalized.contains("/accounts/") ||
            normalized.contains("/challenge/") ||
            normalized.contains("/oauth/")
    }

    // Duplicate navigation guard
    @Volatile private var lastNavigationUrl: String = ""
    @Volatile private var lastNavigationTimestamp: Long = 0L
    private val DUPLICATE_NAV_WINDOW_MS = 500L

    private fun stripQuery(url: String?): String {
        if (url == null) return ""
        return url.substringBefore('?')
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        visualProbeGeneration++
        visualStateGeneration++
        responseProbeCount.set(0)
        responseProbeUrls.clear()
        visualReadyUrl = ""
        compatibilityValidatedUrl = ""
        val previousUrl = activePageUrl
        activePageUrl = url
        delegate.onLoadStateChanged(
            BrowserLoadState.Loading(
                progress = 0,
                url = url,
                startedAt = System.currentTimeMillis(),
            ),
        )
        
        val navigationChanged = previousUrl != url
        val crossSiteReset = NavigationScope.shouldReset(previousUrl, url)
        if (navigationChanged && crossSiteReset) {
            delegate.requestContextStore.clear()
            delegate.facebookRequestContextRegistry.clear()
            delegate.onPageReset()
        }
        // Recovery and fallback limits are scoped to the exact navigation.
        if (navigationChanged) {
            desktopFallbackRequested = false
            delegate.onNavigationStarted(url)
            delegate.onPageChanged(url)
        }

        DebugLogger.logAsync(
            "WEBVIEW_PAGE_STARTED",
            "delegate.sessionId=${delegate.sessionId} | url=${stripQuery(url)}"
        )
    }

    override fun onPageFinished(view: WebView, url: String) {
        super.onPageFinished(view, url)
        NetworkPerfTracker.recordPageChange(url)
        activePageUrl = url
        // Only call delegate.onPageChanged if URL differs from current to prevent recomposition
        delegate.onPageChanged(url)
        DebugLogger.logAsync(
            "WEBVIEW_PAGE_FINISHED",
            "delegate.sessionId=${delegate.sessionId} | url=${stripQuery(url)}"
        )

        val sensitiveInstagramPage = isSensitiveInstagramPage(url)
        if (!sensitiveInstagramPage && delegate.captureLayerEnabled(BrowserCaptureLayer.SERVICE_WORKER)) {
            ServiceWorkerMediaCapture.installIfSupported()
            ServiceWorkerMediaCapture.register(
                sessionId = delegate.sessionId,
                pageUrl = url,
                isActive = delegate.isActive,
                onCandidate = { delegate.onCandidate(it) },
                onSubtitle = { delegate.onSubtitle(it) },
                requestContextStore = delegate.requestContextStore,
                facebookContextRegistry = delegate.facebookRequestContextRegistry,
            )
        } else {
            ServiceWorkerMediaCapture.unregister(delegate.sessionId)
        }

        if (visualReadyUrl != url) {
            delegate.onLoadStateChanged(
                BrowserLoadState.WaitingForVisualCommit(url = url, progress = 100),
            )
        }
        val expectedUrl = url
        val generation = ++visualStateGeneration
        view.postVisualStateCallback(
            generation,
            object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (
                        generation != visualStateGeneration ||
                        !view.isAttachedToWindow
                    ) return

                    val needsInjection = !isSensitiveInstagramPage(expectedUrl) && (
                        delegate.captureLayerEnabled(BrowserCaptureLayer.DOM_MEDIA) ||
                            delegate.captureLayerEnabled(BrowserCaptureLayer.FETCH_XHR) ||
                            delegate.captureLayerEnabled(BrowserCaptureLayer.FACEBOOK_CONTEXT)
                        )
                    if (needsInjection) {
                        view.evaluateJavascript(preparedInjectionScript(), null)
                        DebugLogger.logAsync(
                            "WEBVIEW_CAPTURE_INJECTED",
                            "delegate.sessionId=${delegate.sessionId} | profile=${delegate.currentProfile().type} | url=${stripQuery(expectedUrl)}",
                        )
                    }
                    val finalUrl = view.url ?: expectedUrl
                    markVisualReady(finalUrl, validateCompatibility = true)
                    if (delegate.currentProfile().blankRecoveryEnabled) {
                        scheduleVisualBlankPageProbe(view, finalUrl)
                    }
                }
            },
        )
    }

    override fun onPageCommitVisible(view: WebView, url: String) {
        super.onPageCommitVisible(view, url)
        markVisualReady(url, validateCompatibility = false)
    }

    private fun markVisualReady(
        url: String,
        validateCompatibility: Boolean,
    ) {
        pendingHttpUpgradeOriginal = null
        if (visualReadyUrl != url) {
            visualReadyUrl = url
            delegate.onLoadStateChanged(
                BrowserLoadState.Interactive(
                    url = url,
                    firstVisualAt = System.currentTimeMillis(),
                ),
            )
        }
        // A visual commit makes the page usable, but the host compatibility
        // record is saved only after onPageFinished, capture injection and the
        // post-visual callback have all completed.
        if (validateCompatibility && compatibilityValidatedUrl != url) {
            compatibilityValidatedUrl = url
            delegate.onVisualReady(url)
        }
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
        super.doUpdateVisitedHistory(view, url, isReload)
        delegate.onHistoryUpdated(url, isReload)
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        return handleUrlLoading(
            view = view,
            url = request.url.toString(),
            isForMainFrame = request.isForMainFrame,
            hasGesture = request.hasGesture()
        )
    }

    @Deprecated("Deprecated in Java")
    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
        return handleUrlLoading(
            view = view,
            url = url,
            isForMainFrame = true,
            hasGesture = false
        )
    }

    private fun handleUrlLoading(
        view: WebView,
        url: String,
        isForMainFrame: Boolean,
        hasGesture: Boolean
    ): Boolean {
        val uri = android.net.Uri.parse(url)
        val scheme = uri.scheme?.lowercase()

        // External schemes are opened only after a user gesture. Unknown and
        // script/file schemes are rejected by a unit-testable pure policy.
        when (val decision = ExternalNavigationPolicy.decide(url, hasGesture)) {
            ExternalNavigationDecision.InWebView -> Unit
            is ExternalNavigationDecision.Unsafe -> {
                DebugLogger.logAsync(
                    "WEBVIEW_NAVIGATION_DECISION",
                    "delegate.sessionId=${delegate.sessionId} | decision=BLOCK_UNSAFE_SCHEME | scheme=${decision.scheme}",
                )
                if (isForMainFrame) {
                    delegate.onMainFrameFailure(url, BrowserFailure.UnsafeRedirect)
                }
                return true
            }
            is ExternalNavigationDecision.GestureRequired -> {
                DebugLogger.logAsync(
                    "WEBVIEW_NAVIGATION_DECISION",
                    "delegate.sessionId=${delegate.sessionId} | decision=BLOCK_EXTERNAL_WITHOUT_GESTURE | scheme=${decision.scheme}",
                )
                return true
            }
            ExternalNavigationDecision.IntentScheme -> {
                val handled = runCatching {
                    val parsedIntent = android.content.Intent.parseUri(
                        url,
                        android.content.Intent.URI_INTENT_SCHEME,
                    ).apply {
                        addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                        component = null
                        selector = null
                    }
                    val fallbackUrl = parsedIntent.getStringExtra("browser_fallback_url")
                    runCatching {
                        view.context.startActivity(parsedIntent)
                        true
                    }.getOrElse {
                        if (fallbackUrl?.startsWith("https://", true) == true ||
                            fallbackUrl?.startsWith("http://", true) == true
                        ) {
                            view.loadUrl(fallbackUrl)
                            true
                        } else {
                            false
                        }
                    }
                }.getOrDefault(false)
                DebugLogger.logAsync(
                    "WEBVIEW_EXTERNAL_SCHEME",
                    "scheme=intent | handled=$handled",
                )
                if (!handled && isForMainFrame) {
                    delegate.onMainFrameFailure(
                        url,
                        BrowserFailure.UnsupportedScheme("intent"),
                    )
                }
                return true
            }
            is ExternalNavigationDecision.ExternalApp -> {
                val handled = runCatching {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        uri,
                    ).addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                    view.context.startActivity(intent)
                    true
                }.getOrDefault(false)
                DebugLogger.logAsync(
                    "WEBVIEW_EXTERNAL_SCHEME",
                    "scheme=${decision.scheme} | handled=$handled",
                )
                if (!handled && isForMainFrame) {
                    delegate.onMainFrameFailure(
                        url,
                        BrowserFailure.UnsupportedScheme(decision.scheme),
                    )
                }
                return true
            }
            is ExternalNavigationDecision.Unsupported -> {
                DebugLogger.logAsync(
                    "WEBVIEW_NAVIGATION_DECISION",
                    "delegate.sessionId=${delegate.sessionId} | decision=BLOCK_UNKNOWN_SCHEME | scheme=${decision.scheme}",
                )
                if (isForMainFrame) {
                    delegate.onMainFrameFailure(
                        url,
                        BrowserFailure.UnsupportedScheme(decision.scheme),
                    )
                }
                return true
            }
        }

        // Check HTTP/Cleartext policy. Never silently consume a main-frame
        // navigation: upgrade it to HTTPS so the user sees either the page or a
        // normal WebView error instead of a permanent blank screen.
        if (scheme == "http") {
            val profile = BrowserCompatibilityRegistry.profileFor(url)
            if (!profile.cleartextMode) {
                if (isForMainFrame) {
                    val httpsUrl = url.replaceFirst("http://", "https://")
                    DebugLogger.logAsync(
                        "WEBVIEW_HTTP_UPGRADE",
                        "delegate.sessionId=${delegate.sessionId} | from=${stripQuery(url)} | to=${stripQuery(httpsUrl)}",
                    )
                    if (!view.url.equals(httpsUrl, ignoreCase = true)) {
                        pendingHttpUpgradeOriginal = url
                        view.loadUrl(httpsUrl)
                    }
                }
                return true
            }
        }

        // For main-frame HTTP/HTTPS navigation: let WebView handle it natively.
        // This is critical for Google category tab clicks — returning false
        // allows WebView to navigate immediately without app intervention.
        // Fail-open: We DO NOT block main frame navigations for ads to prevent
        // breaking search engine redirects or click-outs.

        // Allow WebView to handle navigation natively — return false
        // This prevents double-loading and ensures immediate response
        return false
    }

    private fun scheduleVisualBlankPageProbe(view: WebView, expectedUrl: String) {
        val profile = delegate.currentProfile()
        if (!profile.blankRecoveryEnabled) return
        if (desktopFallbackRequested || !delegate.desktopFallbackAllowed()) return
        val probeGeneration = ++visualProbeGeneration
        mainHandler.postDelayed({
            if (
                desktopFallbackRequested ||
                !delegate.desktopFallbackAllowed() ||
                probeGeneration != visualProbeGeneration ||
                view.url != expectedUrl ||
                !view.isAttachedToWindow
            ) {
                return@postDelayed
            }
            captureVisualSample(view, expectedUrl, probeGeneration, sampleNumber = 1)
        }, profile.blankDelay.coerceAtLeast(MIN_VISUAL_PROBE_DELAY_MS))
    }

    private fun captureVisualSample(
        view: WebView,
        expectedUrl: String,
        probeGeneration: Long,
        sampleNumber: Int,
    ) {
        WebViewFrameCapture.capture(view) { analysis ->
            if (
                analysis == null ||
                desktopFallbackRequested ||
                !delegate.desktopFallbackAllowed() ||
                probeGeneration != visualProbeGeneration ||
                view.url != expectedUrl ||
                !view.isAttachedToWindow
            ) {
                if (analysis == null) {
                    DebugLogger.logAsync(
                        "WEBVIEW_FRAME_SAMPLE_UNAVAILABLE",
                        "delegate.sessionId=${delegate.sessionId} | sample=$sampleNumber | url=${stripQuery(expectedUrl)}",
                    )
                }
                return@capture
            }

            DebugLogger.logAsync(
                "WEBVIEW_FRAME_SAMPLE",
                "delegate.sessionId=${delegate.sessionId} | sample=$sampleNumber | blank=${analysis.isVisuallyBlank} | " +
                    "whiteRatio=${"%.4f".format(java.util.Locale.US, analysis.nearWhiteRatio)} | " +
                    "average=${"%.2f".format(java.util.Locale.US, analysis.averageLuminance)} | " +
                    "deviation=${"%.2f".format(java.util.Locale.US, analysis.luminanceDeviation)} | " +
                    "url=${stripQuery(expectedUrl)}",
            )

            if (!analysis.isVisuallyBlank) return@capture
            if (sampleNumber == 1) {
                mainHandler.postDelayed({
                    if (
                        probeGeneration == visualProbeGeneration &&
                        view.url == expectedUrl &&
                        view.isAttachedToWindow
                    ) {
                        captureVisualSample(view, expectedUrl, probeGeneration, sampleNumber = 2)
                    }
                }, VISUAL_PROBE_CONFIRMATION_DELAY_MS)
            } else {
                requestDesktopFallback(
                    view = view,
                    fallbackUrl = expectedUrl,
                    reason = "confirmed_visual_blank",
                )
            }
        }
    }

    private fun requestDesktopFallback(view: WebView, fallbackUrl: String, reason: String) {
        if (desktopFallbackRequested || !delegate.desktopFallbackAllowed()) return
        if (!fallbackUrl.startsWith("https://", true) && !fallbackUrl.startsWith("http://", true)) return
        desktopFallbackRequested = true
        DebugLogger.logAsync(
            "WEBVIEW_DESKTOP_FALLBACK_REQUESTED",
            "delegate.sessionId=${delegate.sessionId} | reason=$reason | url=${stripQuery(fallbackUrl)}",
        )
        mainHandler.post { delegate.onDesktopFallback(view, fallbackUrl, reason) }
    }

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? = NetworkPerfTracker.measureIntercept(request.url.toString(), request.isForMainFrame, request.url.scheme, delegate.adBlockingEnabled()) {
        val url = request.url.toString()
        // Login, challenge and OAuth pages must remain an untouched first-party
        // Instagram experience. Do not inject, inspect, probe or ad-block these
        // requests; session cookies are read later through CookieManager only.
        if (isSensitiveInstagramPage(activePageUrl)) {
            return@measureIntercept null
        }
        val adbEnabled = delegate.adBlockingEnabled()
        // Ad blocking is independently switchable from media interception.
        // Main-frame requests always remain fail-open.
        if (adbEnabled && !request.isForMainFrame && NetworkPerfTracker.measureAdBlock(url) { AdBlockRules.shouldBlock(url) }) {
            NetworkPerfTracker.measureLogger {
                DebugLogger.log("WEBVIEW_BLOCKED_RESOURCE", "url: ${stripQuery(url)}")
            }
            delegate.onBlockedResource()
            return@measureIntercept AdBlockRules.emptyResponse(url)
        }
        if (!delegate.captureLayerEnabled(BrowserCaptureLayer.NETWORK_INTERCEPT)) {
            return@measureIntercept null
        }
        val headers = NetworkPerfTracker.measureHeaderFilter {
            request.requestHeaders
                .filterKeys { it.lowercase() in SAFE_HEADER_NAMES || it.startsWith("x-", true) }
        }
        delegate.requestContextStore.observe(
            pageUrl = activePageUrl,
            requestUrl = url,
            headers = headers,
        )
        val contextualHeaders = delegate.requestContextStore.enrich(
            pageUrl = activePageUrl,
            mediaUrl = url,
            captured = headers,
        )
        subtitleMimeType(url)?.let { mimeType ->
            mainHandler.post {
                delegate.onSubtitle(
                    MediaSubtitle(
                        url = url,
                        label = "Altyazı",
                        mimeType = mimeType,
                        headers = contextualHeaders,
                    ),
                )
            }
            return@measureIntercept null
        }
        val kind = NetworkPerfTracker.measureMediaClassifier {
            MediaClassifier.classify(url)
        }
        val pageUrlAtRequest = activePageUrl
        val probeHeaders = contextualHeaders + mapOf(
            "User-Agent" to delegate.userAgent,
            "Referer" to (
                headers.entries
                    .firstOrNull { it.key.equals("referer", ignoreCase = true) }
                    ?.value
                    ?: pageUrlAtRequest
                ),
        )
        if (kind != MediaKind.UNKNOWN && MediaCandidateFilter.shouldAccept(url, kind)) {
            NetworkPerfTracker.recordMediaCandidate()
            val candidatePageUrl = request.requestHeaders.entries
                .firstOrNull { it.key.equals("referer", ignoreCase = true) }
                ?.value
                ?: activePageUrl
            val facebookContext = delegate.facebookRequestContextRegistry.resolve(
                requestUrl = url,
                referer = candidatePageUrl,
            )
            val candidate = MediaCandidate(
                url = url,
                pageUrl = candidatePageUrl,
                kind = kind,
                headers = contextualHeaders,
                observedInWebView = true,
                mediaContextId = facebookContext?.mediaContextId,
                platformMediaId = facebookContext?.platformMediaId
                    ?: delegate.requestContextStore.getPlatformMediaId(candidatePageUrl, url),
                postId = facebookContext?.postId,
                permalink = facebookContext?.permalink,
                requestGroupId = facebookContext?.requestGroupId,
            )
            mainHandler.post { delegate.onCandidate(candidate) }
        }
        if (
            delegate.captureLayerEnabled(BrowserCaptureLayer.PASSIVE_PROBE) &&
            (kind == MediaKind.UNKNOWN || kind in MANIFEST_KINDS)
        ) {
            val probeUrls = buildList {
                if (
                    kind in MANIFEST_KINDS ||
                    MediaResponseDetector.shouldProbe(
                        url = url,
                        pageUrl = pageUrlAtRequest,
                        method = request.method,
                        isMainFrame = request.isForMainFrame,
                        headers = request.requestHeaders,
                    )
                ) {
                    add(url)
                }
                addAll(EmbeddedMediaUrlExtractor.extract(url))
            }.distinct()

            probeUrls.forEach { probeUrl ->
                if (!responseProbeUrls.add(probeUrl)) return@forEach
                val probeCount = responseProbeCount.incrementAndGet()
                delegate.onProbeCountChanged(probeCount)
                if (probeCount > MAX_RESPONSE_PROBES_PER_PAGE) return@forEach
                PassiveMediaResponseProbe.enqueue(
                    url = probeUrl,
                    pageUrl = pageUrlAtRequest,
                    headers = probeHeaders,
                ) { candidate ->
                    mainHandler.post {
                        if (activePageUrl == pageUrlAtRequest) {
                            NetworkPerfTracker.recordMediaCandidate()
                            val context = delegate.facebookRequestContextRegistry.resolve(
                                requestUrl = candidate.url,
                                referer = pageUrlAtRequest,
                            )
                            delegate.onCandidate(
                                candidate.copy(
                                    mediaContextId = candidate.mediaContextId
                                        ?: context?.mediaContextId,
                                    platformMediaId = candidate.platformMediaId
                                        ?: context?.platformMediaId
                                        ?: delegate.requestContextStore
                                            .getPlatformMediaId(pageUrlAtRequest, probeUrl),
                                    postId = candidate.postId ?: context?.postId,
                                    permalink = candidate.permalink ?: context?.permalink,
                                    requestGroupId = candidate.requestGroupId
                                        ?: context?.requestGroupId,
                                ),
                            )
                        }
                    }
                }
            }
        }
        null
    }

    @SuppressLint("WebViewClientOnReceivedSslError")
    @RequiresApi(Build.VERSION_CODES.O_MR1)
    override fun onSafeBrowsingHit(
        view: WebView,
        request: WebResourceRequest,
        threatType: Int,
        callback: SafeBrowsingResponse,
    ) {
        callback.backToSafety(true)
        if (request.isForMainFrame) {
            delegate.onMainFrameFailure(
                request.url.toString(),
                BrowserFailure.UnsafeRedirect,
            )
        }
    }

    override fun onReceivedSslError(
        view: WebView,
        handler: android.webkit.SslErrorHandler,
        error: android.net.http.SslError
    ) {
        // Phase 9: Secure SSL handling - do not auto-proceed
        DebugLogger.logAsync(
            "WEBVIEW_SSL_ERROR",
            "url: ${error.url} | error: ${error.primaryError}"
        )
        handler.cancel()
        val errorUrl = error.url.orEmpty()
        // Android does not expose isForMainFrame for SSL errors. Do not replace
        // an otherwise usable page with an error screen when only a subresource
        // certificate fails. Treat it as main-frame only when it matches the
        // currently committed/active page identity.
        if (isCurrentMainFrameUrl(view.url, errorUrl)) {
            delegate.onMainFrameFailure(
                errorUrl,
                BrowserFailure.SslError(error.primaryError),
            )
        } else {
            DebugLogger.logAsync(
                "WEBVIEW_SUBRESOURCE_SSL_ERROR_CANCELLED",
                "url=${stripQuery(errorUrl)}",
            )
        }
    }

    private fun isCurrentMainFrameUrl(currentUrl: String?, errorUrl: String): Boolean {
        if (errorUrl.isBlank()) return currentUrl.isNullOrBlank()
        val currentIdentity = stripFragmentAndQuery(currentUrl)
        val errorIdentity = stripFragmentAndQuery(errorUrl)
        return currentIdentity.isBlank() || currentIdentity == errorIdentity
    }

    private fun stripFragmentAndQuery(url: String?): String = url
        .orEmpty()
        .substringBefore('#')
        .substringBefore('?')
        .trimEnd('/')

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: android.webkit.WebResourceError,
    ) {
        super.onReceivedError(view, request, error)
        DebugLogger.log(
            "WEBVIEW_RESOURCE_ERROR",
            "url=${stripQuery(request.url.toString())} | mainFrame=${request.isForMainFrame} | error=${error.errorCode}",
        )
        if (request.isForMainFrame) {
            val failure = if (pendingHttpUpgradeOriginal != null) {
                BrowserFailure.CleartextBlocked
            } else {
                BrowserFailureMapper.fromWebViewError(
                    error.errorCode,
                    error.description?.toString(),
                )
            }
            delegate.onMainFrameFailure(request.url.toString(), failure)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onReceivedError(
        view: WebView,
        errorCode: Int,
        description: String?,
        failingUrl: String?,
    ) {
        super.onReceivedError(view, errorCode, description, failingUrl)
        val failure = if (pendingHttpUpgradeOriginal != null) {
            BrowserFailure.CleartextBlocked
        } else {
            BrowserFailureMapper.fromWebViewError(errorCode, description)
        }
        delegate.onMainFrameFailure(failingUrl.orEmpty(), failure)
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse,
    ) {
        super.onReceivedHttpError(view, request, errorResponse)
        DebugLogger.log(
            "WEBVIEW_HTTP_ERROR",
            "url=${stripQuery(request.url.toString())} | mainFrame=${request.isForMainFrame} | status=${errorResponse.statusCode}",
        )
        if (request.isForMainFrame) {
            delegate.onMainFrameFailure(
                request.url.toString(),
                BrowserFailure.HttpError(
                    errorResponse.statusCode,
                    errorResponse.reasonPhrase,
                ),
            )
        }
    }

    override fun onReceivedHttpAuthRequest(
        view: WebView,
        handler: HttpAuthHandler,
        host: String,
        realm: String,
    ) {
        showHttpAuthDialog(view, handler, host, realm)
    }

    override fun onFormResubmission(
        view: WebView,
        dontResend: Message,
        resend: Message,
    ) {
        android.app.AlertDialog.Builder(view.context)
            .setTitle("Formu yeniden gönder")
            .setMessage("Bu sayfa daha önce gönderilen form verilerini tekrar göndermek istiyor.")
            .setPositiveButton("Yeniden gönder") { _, _ -> resend.sendToTarget() }
            .setNegativeButton("İptal") { _, _ -> dontResend.sendToTarget() }
            .setOnCancelListener { dontResend.sendToTarget() }
            .show()
    }

    private fun showHttpAuthDialog(
        view: WebView,
        handler: HttpAuthHandler,
        host: String,
        realm: String,
    ) {
        val container = android.widget.LinearLayout(view.context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val padding = (20 * resources.displayMetrics.density).toInt()
            setPadding(padding, 0, padding, 0)
        }
        val username = android.widget.EditText(view.context).apply {
            hint = "Kullanıcı adı"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        val password = android.widget.EditText(view.context).apply {
            hint = "Şifre"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        container.addView(username)
        container.addView(password)
        android.app.AlertDialog.Builder(view.context)
            .setTitle("Site kimlik doğrulaması")
            .setMessage("$host ${realm.takeIf(String::isNotBlank)?.let { "($it)" }.orEmpty()}")
            .setView(container)
            .setPositiveButton("Devam et") { _, _ ->
                handler.proceed(username.text.toString(), password.text.toString())
            }
            .setNegativeButton("İptal") { _, _ -> handler.cancel() }
            .setOnCancelListener { handler.cancel() }
            .show()
    }

    override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
        delegate.onRendererCrash(view, detail.didCrash())
        return true
    }

    private companion object {
        const val MIN_VISUAL_PROBE_DELAY_MS = 1_500L
        const val VISUAL_PROBE_CONFIRMATION_DELAY_MS = 1_200L
        const val MAX_RESPONSE_PROBES_PER_PAGE = 15
        val MANIFEST_KINDS = setOf(MediaKind.HLS, MediaKind.DASH)
        fun subtitleMimeType(url: String): String? = when {
            url.substringBefore('?').endsWith(".vtt", true) -> "text/vtt"
            url.substringBefore('?').endsWith(".srt", true) -> "application/x-subrip"
            else -> null
        }

        val SAFE_HEADER_NAMES = setOf(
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
}
