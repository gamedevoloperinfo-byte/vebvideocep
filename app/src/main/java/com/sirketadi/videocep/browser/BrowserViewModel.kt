package com.sirketadi.videocep.browser

import android.content.MutableContextWrapper
import android.webkit.WebView
import com.sirketadi.videocep.browser.engine.BrowserWebViewSettingsApplier
import com.sirketadi.videocep.browser.engine.WebViewPurpose
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import java.util.UUID

class BrowserViewModel : ViewModel() {
    private val blankRecoveryMachines = mutableMapOf<String, BlankScreenRecoveryStateMachine>()
    val sessionManager = BrowserSessionManager { sessionId ->
        blankRecoveryMachines.remove(sessionId)
    }

    private var isInitialized = false

    fun init(initialUrl: String?) {
        if (!isInitialized) {
            val session = sessionManager.activeSession ?: sessionManager.createSession()
            initialUrl?.takeIf(String::isNotBlank)?.let { value ->
                applyUserNavigation(session, normalizeAddress(value))
            }
            isInitialized = true
            return
        }

        initialUrl?.takeIf(String::isNotBlank)?.let { value ->
            val session = sessionManager.activeSession ?: sessionManager.createSession()
            val normalized = normalizeAddress(value)
            val current = session?.webViewInstance?.url ?: session?.pageUrl
            if (!current.equals(normalized, ignoreCase = true)) {
                applyUserNavigation(session, normalized)
                session?.webViewInstance?.loadUrl(normalized)
                DebugLogger.log(
                    "EXTERNAL_URL_OPENED_IN_ACTIVE_SESSION",
                    "sessionId=${session?.sessionId} | url=${normalized.substringBefore('?')}",
                )
            }
        } ?: DebugLogger.log("LIFECYCLE", "BROWSER_SESSION_STATE_RETAINED")
    }

    private fun applyUserNavigation(session: BrowserSession?, url: String) {
        session ?: return
        session.pageUrl = url
        session.address = url
        session.lastUserRequestedUrl = url
        session.currentNavigationOrigin = NavigationOrigin.USER
        session.lastFailure = null
    }

    fun onAttached(session: BrowserSession) {
        DebugLogger.log("SESSION_ATTACHED", "id: ${session.sessionId}")
        DebugLogger.log("LIFECYCLE", "WEBVIEW_INSTANCE_ATTACHED | instanceId: ${session.sessionId}")
    }

    fun onDetached(session: BrowserSession) {
        val wrapper = session.webViewInstance?.context as? MutableContextWrapper
        wrapper?.let { it.baseContext = it.applicationContext }
        DebugLogger.log("SESSION_DETACHED", "id: ${session.sessionId}")
        DebugLogger.log("LIFECYCLE", "WEBVIEW_INSTANCE_DETACHED | instanceId: ${session.sessionId}")
    }

    override fun onCleared() {
        super.onCleared()
        sessionManager.destroyAll()
        blankRecoveryMachines.clear()
    }

    fun normalizeAddress(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isBlank()) return "https://www.google.com"
        if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) return trimmed
        return if (trimmed.contains(' ') || !trimmed.contains('.')) {
            "https://www.google.com/search?q=" + android.net.Uri.encode(trimmed)
        } else {
            "https://" + trimmed
        }
    }

    private val MAX_AUTOMATIC_RENDERER_RECOVERY_ATTEMPTS = 2
    private val RENDERER_RECOVERY_WINDOW_MS = 120_000L

    fun handleRendererCrash(session: BrowserSession, view: WebView, didCrash: Boolean) {
        if (session.recoveryState == RendererRecoveryState.CLOSED) return
        
        if (session.webViewInstance !== view) {
            DebugLogger.log("RENDERER_STALE_CALLBACK_IGNORED", "sessionId=${session.sessionId}")
            return
        }
        
        if (session.recoveryState == RendererRecoveryState.RECOVERING) {
            return
        }

        session.recoveryState = RendererRecoveryState.CRASH_DETECTED
        session.lastFailure = BrowserFailure.RendererCrashed
        session.loadState = BrowserLoadState.Recovering(
            session.pageUrl,
            BlankRecoveryState.HARD_RECREATION,
        )

        val now = System.currentTimeMillis()
        if (now - session.lastRendererCrashTimestamp > RENDERER_RECOVERY_WINDOW_MS) {
            session.rendererRecoveryAttemptCount = 0
        }
        
        session.lastRendererCrashTimestamp = now
        session.rendererRecoveryAttemptCount++

        val attempt = session.rendererRecoveryAttemptCount

        DebugLogger.log(
            "RENDERER_PROCESS_GONE",
            "sessionId=${session.sessionId} | didCrash=$didCrash | currentUrl=${session.pageUrl} | sessionState=${session.recoveryState} | timestamp=$now"
        )
        
        DebugLogger.log("RENDERER_RECOVERY_REQUESTED", "sessionId=${session.sessionId} | attempt=$attempt")

        // A renderer-gone WebView must never be reused, but its navigation state
        // may still be serializable on some devices. Capture it defensively before
        // detaching/destroying so the canonical WebView host can restore URL,
        // history and scroll position. Every operation is guarded because the
        // platform may reject state access after a hard renderer failure.
        session.lastRecoverySnapshot = captureRendererRecoverySnapshot(session, view)

        val parent = view.parent as? android.view.ViewGroup
        val parentBefore = parent?.javaClass?.simpleName
        parent?.removeView(view)
        val parentAfter = view.parent?.javaClass?.simpleName

        DebugLogger.log("RENDERER_CRASHED_WEBVIEW_DETACHED", "sessionId=${session.sessionId} | parentBefore=$parentBefore | parentAfter=$parentAfter")

        view.destroy()
        DebugLogger.log("RENDERER_CRASHED_WEBVIEW_DESTROYED", "sessionId=${session.sessionId}")
        
        session.webViewInstance = null
        
        if (attempt <= MAX_AUTOMATIC_RENDERER_RECOVERY_ATTEMPTS) {
            session.recoveryState = RendererRecoveryState.RECOVERING
            session.webViewGeneration++
            DebugLogger.log("RENDERER_RECOVERY_STARTED", "sessionId=${session.sessionId} | attempt=$attempt")
        } else {
            session.recoveryState = RendererRecoveryState.USER_ACTION_REQUIRED
            session.loadState = BrowserLoadState.Failed(
                session.pageUrl,
                BrowserFailure.RendererCrashed,
            )
            DebugLogger.log("RENDERER_RECOVERY_LIMIT_REACHED", "sessionId=${session.sessionId} | attemptCount=$attempt | windowMs=$RENDERER_RECOVERY_WINDOW_MS")
        }
    }
    

    private fun captureRendererRecoverySnapshot(
        session: BrowserSession,
        view: WebView,
    ): BlankRecoverySnapshot {
        val currentUrl = view.url
            ?.takeIf(String::isNotBlank)
            ?: session.pageUrl.takeIf(String::isNotBlank)
            ?: "about:blank"
        val profile = session.compatibilityProfileOverride
            ?.let(BrowserCompatibilityRegistry::profileForType)
            ?: BrowserCompatibilityRegistry.profileFor(currentUrl)

        val historyUrls = runCatching {
            val list = view.copyBackForwardList()
            buildList {
                for (index in 0 until list.size) {
                    list.getItemAtIndex(index)?.url?.let(::add)
                }
            }
        }.getOrDefault(emptyList())

        val stateBundle = runCatching {
            android.os.Bundle().also { bundle ->
                checkNotNull(view.saveState(bundle))
            }
        }.getOrNull()

        return BlankRecoverySnapshot(
            url = currentUrl,
            scrollX = runCatching { view.scrollX }.getOrDefault(0),
            scrollY = runCatching { view.scrollY }.getOrDefault(0),
            historyUrls = historyUrls,
            profileType = profile.type,
            desktopMode = profile.type == ProfileType.DESKTOP_COMPATIBILITY,
            stateBundle = stateBundle,
        )
    }

    fun reloadCrashedSession(session: BrowserSession) {
        DebugLogger.log("RENDERER_USER_RELOAD_REQUESTED", "sessionId=${session.sessionId}")
        session.rendererRecoveryAttemptCount = 0
        session.recoveryState = RendererRecoveryState.HEALTHY
        session.lastFailure = null
        session.currentNavigationOrigin = NavigationOrigin.RESTORE
        session.loadState = BrowserLoadState.Recovering(
            session.pageUrl,
            BlankRecoveryState.HARD_RECREATION,
        )
        session.webViewGeneration++
    }

    fun getBlankRecoveryMachine(session: BrowserSession): BlankScreenRecoveryStateMachine {
        return blankRecoveryMachines.getOrPut(session.sessionId) {
            BlankScreenRecoveryStateMachine(
                session = session,
                onProfileSwitch = { s, profileType ->
                    val profile = BrowserCompatibilityRegistry.profileForType(profileType)
                    s.compatibilityProfileOverride = profileType
                    s.desktopCompatibilityMode = false
                    s.currentNavigationOrigin = NavigationOrigin.RECOVERY
                    s.webViewInstance?.let { webView ->
                        BrowserWebViewSettingsApplier.apply(
                            context = webView.context,
                            webView = webView,
                            profile = profile,
                            purpose = WebViewPurpose.RECOVERY,
                        )
                        webView.post { webView.reload() }
                    }
                    DebugLogger.log(
                        "BLANK_RECOVERY_ON_PROFILE_SWITCH",
                        "sessionId=${s.sessionId} | profile=$profileType | reload=true",
                    )
                },
                onHardRecreation = { s, snapshot ->
                    s.desktopFallbackAttempted = true
                    s.compatibilityProfileOverride = snapshot.profileType
                    s.desktopCompatibilityMode = false
                    s.webViewInstance?.stopLoading()
                    (s.webViewInstance?.parent as? android.view.ViewGroup)?.removeView(s.webViewInstance)
                    s.webViewInstance?.destroy()
                    s.webViewInstance = null
                    s.webViewGeneration++
                    s.currentNavigationOrigin = NavigationOrigin.RESTORE
                    s.lastRecoverySnapshot = snapshot
                    DebugLogger.log(
                        "BLANK_RECOVERY_ON_HARD_RECREATION",
                        "sessionId=${s.sessionId} | generation=${s.webViewGeneration} | url=${snapshot.url}"
                    )
                }
            )
        }
    }

    fun applyProfileForNavigation(session: BrowserSession, url: String) {
        val webView = session.webViewInstance ?: return
        val profile = com.sirketadi.videocep.browser.engine.BrowserWebViewHost
            .effectiveProfile(webView.context, session)
        BrowserWebViewSettingsApplier.apply(
            context = webView.context,
            webView = webView,
            profile = profile,
            purpose = WebViewPurpose.MAIN_TAB,
        )
        DebugLogger.log(
            "BROWSER_PROFILE_APPLIED_FOR_NAVIGATION",
            "sessionId=${session.sessionId} | profile=${profile.type} | url=${url.substringBefore('?')}",
        )
    }

    fun retrySession(session: BrowserSession) {
        session.lastFailure = null
        session.loadState = BrowserLoadState.Loading(
            progress = 0,
            url = session.pageUrl,
            startedAt = System.currentTimeMillis(),
        )
        session.currentNavigationOrigin = NavigationOrigin.RELOAD
        val webView = session.webViewInstance
        if (webView != null) {
            webView.reload()
        } else {
            // A constructor/provider failure has no WebView to reload. Force the
            // keyed host to execute its guarded creation boundary again.
            session.webViewGeneration++
            DebugLogger.log(
                "WEBVIEW_CREATION_RETRY_REQUESTED",
                "sessionId=${session.sessionId} | generation=${session.webViewGeneration}",
            )
        }
    }

    fun activateSafeBaseline(session: BrowserSession) {
        session.compatibilityProfileOverride = ProfileType.SAFE_BASELINE
        session.compatibilityBisectStep = 0
        session.desktopCompatibilityMode = false
        session.disabledCaptureLayers.clear()
        session.disabledCaptureLayers.addAll(
            BrowserLayerBisectController.disabledLayersFor(
                BrowserLayerBisectController.steps.first(),
            ),
        )
        ServiceWorkerMediaCapture.unregister(session.sessionId)
        session.desktopFallbackAttempted = true
        session.lastFailure = null
        session.currentNavigationOrigin = NavigationOrigin.RECOVERY
        val profile = BrowserCompatibilityRegistry.SAFE_BASELINE
        val webView = session.webViewInstance
        if (webView != null) {
            BrowserWebViewSettingsApplier.apply(
                context = webView.context,
                webView = webView,
                profile = profile,
                purpose = WebViewPurpose.RECOVERY,
            )
            webView.reload()
        } else {
            session.webViewGeneration++
        }
        session.loadState = BrowserLoadState.Loading(
            progress = 0,
            url = session.pageUrl,
            startedAt = System.currentTimeMillis(),
        )
    }

    fun advanceCompatibilityBisect(session: BrowserSession) {
        val current = session.compatibilityBisectStep ?: 0
        val next = BrowserLayerBisectController.next(current) ?: return
        session.compatibilityBisectStep = next.index
        session.compatibilityProfileOverride = ProfileType.SAFE_BASELINE
        session.disabledCaptureLayers.clear()
        session.disabledCaptureLayers.addAll(
            BrowserLayerBisectController.disabledLayersFor(next),
        )
        if (BrowserCaptureLayer.SERVICE_WORKER in session.disabledCaptureLayers) {
            ServiceWorkerMediaCapture.unregister(session.sessionId)
        }
        session.lastFailure = null
        session.currentNavigationOrigin = NavigationOrigin.RECOVERY
        val webView = session.webViewInstance
        if (webView != null) {
            val profile = com.sirketadi.videocep.browser.engine.BrowserWebViewHost
                .effectiveProfile(webView.context, session)
            BrowserWebViewSettingsApplier.apply(
                context = webView.context,
                webView = webView,
                profile = profile,
                purpose = WebViewPurpose.RECOVERY,
            )
            webView.reload()
        } else {
            session.webViewGeneration++
        }
        session.loadState = BrowserLoadState.Loading(
            progress = 0,
            url = session.pageUrl,
            startedAt = System.currentTimeMillis(),
        )
    }

    /**
     * Ends layer bisection while retaining the last successful host-level
     * compatibility result recorded by BrowserScreen.
     */
    fun stopCompatibilityBisect(session: BrowserSession) {
        session.compatibilityProfileOverride = null
        session.compatibilityBisectStep = null
        session.desktopCompatibilityMode = false
        session.disabledCaptureLayers.clear()
        session.desktopFallbackAttempted = false
        session.currentNavigationOrigin = NavigationOrigin.RELOAD
        val webView = session.webViewInstance
        if (webView != null) {
            val profile = com.sirketadi.videocep.browser.engine.BrowserWebViewHost
                .effectiveProfile(webView.context, session)
            BrowserWebViewSettingsApplier.apply(
                context = webView.context,
                webView = webView,
                profile = profile,
                purpose = WebViewPurpose.MAIN_TAB,
            )
            webView.reload()
        } else {
            session.webViewGeneration++
        }
    }

    /** Clears the learned host override and returns to the registry default. */
    fun useDefaultProfile(session: BrowserSession) {
        session.webViewInstance?.context?.let { context ->
            SiteCompatibilityStore(context).clearHost(session.pageUrl)
        }
        session.compatibilityProfileOverride = null
        session.compatibilityBisectStep = null
        session.desktopCompatibilityMode = false
        session.disabledCaptureLayers.clear()
        session.desktopFallbackAttempted = false
        session.currentNavigationOrigin = NavigationOrigin.USER
        val webView = session.webViewInstance
        if (webView != null) {
            val profile = BrowserCompatibilityRegistry.profileFor(session.pageUrl)
            BrowserWebViewSettingsApplier.apply(
                context = webView.context,
                webView = webView,
                profile = profile,
                purpose = WebViewPurpose.MAIN_TAB,
            )
            webView.reload()
        } else {
            session.webViewGeneration++
        }
    }

    fun activateDesktopCompatibilityFallback(
        session: BrowserSession,
        view: WebView,
        fallbackUrl: String,
        reason: String,
    ): Boolean {
        if (session.recoveryState == RendererRecoveryState.CLOSED) return false
        getBlankRecoveryMachine(session).onBlankScreenSuspected(view)
        return true
    }
}
