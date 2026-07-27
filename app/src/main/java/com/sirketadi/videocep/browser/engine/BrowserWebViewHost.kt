package com.sirketadi.videocep.browser.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import com.sirketadi.videocep.browser.BlankRecoverySnapshot
import com.sirketadi.videocep.browser.BrowserCompatibilityProfile
import com.sirketadi.videocep.browser.BrowserCompatibilityRegistry
import com.sirketadi.videocep.browser.BrowserLoadState
import com.sirketadi.videocep.browser.BrowserLayerBisectController
import com.sirketadi.videocep.browser.BrowserSession
import com.sirketadi.videocep.browser.DebugLogger
import com.sirketadi.videocep.browser.ProfileType
import com.sirketadi.videocep.browser.RendererRecoveryState
import com.sirketadi.videocep.browser.SiteCompatibilityStore

@SuppressLint("JavascriptInterface")
object BrowserWebViewHost {
    fun getOrCreateAndConfigureWebView(
        activityContext: Context,
        session: BrowserSession,
        chromeClient: WebChromeClient,
        client: WebViewClient,
        bridgeName: String,
        javascriptInterface: Any,
    ): WebView {
        val isNewlyCreated = session.webViewInstance == null
        val snapshot = if (isNewlyCreated) session.lastRecoverySnapshot else null
        if (snapshot != null) {
            session.compatibilityProfileOverride = snapshot.profileType
            session.desktopCompatibilityMode = false
        }

        val purpose = if (snapshot != null) {
            WebViewPurpose.RECOVERY
        } else {
            WebViewPurpose.MAIN_TAB
        }
        val instance = session.webViewInstance ?: run {
            val startedAt = System.currentTimeMillis()
            BrowserWebViewFactory.create(activityContext, purpose).also { created ->
                session.webViewInstance = created
                DebugLogger.log(
                    "LIFECYCLE",
                    "WEBVIEW_INSTANCE_CREATED | instanceId=${session.sessionId} | purpose=$purpose | elapsedMs=${System.currentTimeMillis() - startedAt}",
                )
            }
        }

        (instance.context as? MutableContextWrapper)?.baseContext = activityContext
        val profile = effectiveProfile(activityContext, session)
        BrowserWebViewSettingsApplier.apply(
            context = activityContext,
            webView = instance,
            profile = profile,
            purpose = purpose,
        )

        instance.apply {
            webChromeClient = chromeClient
            removeJavascriptInterface(bridgeName)
            addJavascriptInterface(javascriptInterface, bridgeName)
            webViewClient = client
        }

        if (isNewlyCreated) {
            restoreOrLoad(instance, session, snapshot)
        } else {
            DebugLogger.log(
                "LIFECYCLE",
                "WEBVIEW_INSTANCE_REUSED | instanceId=${session.sessionId} | profile=${profile.type}",
            )
        }
        return instance
    }

    fun effectiveProfile(
        context: Context,
        session: BrowserSession,
    ): BrowserCompatibilityProfile {
        // One canonical profile source. Migrate the legacy boolean once and
        // immediately clear it so it can never become a second decision source.
        if (session.compatibilityProfileOverride == null && session.desktopCompatibilityMode) {
            session.compatibilityProfileOverride = ProfileType.DESKTOP_COMPATIBILITY
        }
        session.desktopCompatibilityMode = false

        val baseProfile = session.compatibilityProfileOverride?.let {
            BrowserCompatibilityRegistry.profileForType(it)
        } ?: SiteCompatibilityStore(context).get(session.pageUrl)?.let { record ->
            session.disabledCaptureLayers.clear()
            session.disabledCaptureLayers.addAll(record.disabledLayers)
            val stored = BrowserCompatibilityRegistry.profileForType(record.profileType)
            stored.copy(
                captureLayers = record.enabledLayersOverride ?: stored.captureLayers,
                adblockMode = record.adblockEnabledOverride?.let { enabled ->
                    if (enabled) "enabled" else "disabled"
                } ?: stored.adblockMode,
                recoveryPolicy = record.blankRecoveryEnabledOverride?.let { enabled ->
                    if (enabled) "standard" else "none"
                } ?: stored.recoveryPolicy,
            )
        } ?: run {
            session.disabledCaptureLayers.clear()
            BrowserCompatibilityRegistry.profileFor(session.pageUrl)
        }

        val bisectStep = session.compatibilityBisectStep
            ?.let { index -> BrowserLayerBisectController.steps.firstOrNull { it.index == index } }
            ?: return baseProfile

        return BrowserCompatibilityRegistry.SAFE_BASELINE.copy(
            captureLayers = bisectStep.enabledLayers,
            adblockMode = if (bisectStep.adBlockEnabled) "enabled" else "disabled",
            recoveryPolicy = if (bisectStep.blankRecoveryEnabled) "standard" else "none",
        )
    }

    private fun restoreOrLoad(
        webView: WebView,
        session: BrowserSession,
        snapshot: BlankRecoverySnapshot?,
    ) {
        if (snapshot == null) {
            val currentUrl = session.pageUrl
            if (currentUrl.isNotBlank()) {
                session.loadState = BrowserLoadState.Loading(
                    progress = 0,
                    url = currentUrl,
                    startedAt = System.currentTimeMillis(),
                )
                DebugLogger.log(
                    "LIFECYCLE",
                    "WEBVIEW_LOAD_URL_REQUESTED | url=${currentUrl.substringBefore('?')}",
                )
                webView.loadUrl(currentUrl)
            }
            return
        }

        DebugLogger.log(
            "LIFECYCLE",
            "WEBVIEW_RESTORE_STATE_REQUESTED | url=${snapshot.url.substringBefore('?')}",
        )
        val restored = snapshot.stateBundle?.let(webView::restoreState) != null
        if (!restored) webView.loadUrl(snapshot.url)
        session.loadState = BrowserLoadState.WaitingForVisualCommit(
            url = snapshot.url,
            progress = session.loadProgress,
        )
        webView.postVisualStateCallback(
            snapshot.timestamp,
            object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (session.webViewInstance !== webView) return
                    webView.scrollTo(snapshot.scrollX, snapshot.scrollY)
                    if (session.lastRecoverySnapshot === snapshot) {
                        session.lastRecoverySnapshot = null
                    }
                    if (session.recoveryState == RendererRecoveryState.RECOVERING) {
                        session.recoveryState = RendererRecoveryState.HEALTHY
                    }
                    session.loadState = BrowserLoadState.Interactive(
                        url = webView.url ?: snapshot.url,
                        firstVisualAt = System.currentTimeMillis(),
                    )
                    DebugLogger.log(
                        "LIFECYCLE",
                        "WEBVIEW_RESTORE_STATE_COMPLETED | restored=$restored | scroll=${snapshot.scrollX},${snapshot.scrollY}",
                    )
                }
            },
        )
    }
}
