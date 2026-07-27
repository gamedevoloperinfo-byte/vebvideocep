package com.sirketadi.videocep.browser

import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

enum class RendererRecoveryState {
    HEALTHY, CRASH_DETECTED, RECOVERING, RECOVERED, USER_ACTION_REQUIRED, CLOSED
}

class BrowserSession(val sessionId: String = UUID.randomUUID().toString().take(8)) {
    var webViewInstance: WebView? = null
    val candidateStore = CandidateStore(sessionId = sessionId)
    internal val requestContextStore = SiteRequestContextStore()
    internal val facebookRequestContextRegistry =
        FacebookRequestContextRegistry(browserSessionId = sessionId)
    internal val facebookInlineDashStore = FacebookInlineDashStore()
    val variants = mutableStateListOf<MediaVariant>()
    val capturedSubtitles = mutableStateListOf<MediaSubtitle>()
    val activeVideoSessions = mutableStateMapOf<String, ActiveVideoSession>()
    val bridgeName = "VideoCepBridge_" + UUID.randomUUID().toString().replace("-", "")

    var pageUrl by mutableStateOf("")
    var address by mutableStateOf("")
    var lastUserRequestedUrl = ""
    var desktopFallbackAttempted = false
    var desktopRecoveryLevel = 0 // 0: None, 1: Soft, 2: Profile, 3: Hard
    var desktopCompatibilityMode = false
    var compatibilityProfileOverride: ProfileType? = null
    var lastRecoverySnapshot: BlankRecoverySnapshot? = null
    var loadState by mutableStateOf<BrowserLoadState>(BrowserLoadState.Idle)
    var lastFailure by mutableStateOf<BrowserFailure?>(null)
    var loadProgress by mutableStateOf(0)
    var currentNavigationOrigin: NavigationOrigin = NavigationOrigin.USER
    var navigationSequence: Long = 0L
    var currentNavigationId: Long = 0L
    var blockedResourceCount: Int = 0
    var responseProbeCount: Int = 0
    val disabledCaptureLayers = mutableSetOf<BrowserCaptureLayer>()
    var compatibilityBisectStep by mutableStateOf<Int?>(null)
    
    var title by mutableStateOf("")
    var pageTitle by mutableStateOf("")
    var favicon by mutableStateOf<android.graphics.Bitmap?>(null)
    
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    
    val creationTime = System.currentTimeMillis()
    var lastUsedTime = System.currentTimeMillis()
    
    var isActive by mutableStateOf(false)

    var webViewGeneration by mutableStateOf(0)
    var recoveryState by mutableStateOf(RendererRecoveryState.HEALTHY)
    var rendererRecoveryAttemptCount = 0
    var lastRendererCrashTimestamp = 0L

    fun release() {
        ServiceWorkerMediaCapture.unregister(sessionId)
        candidateStore.close()
        requestContextStore.clear()
        facebookRequestContextRegistry.clear()
        facebookInlineDashStore.clear()
        variants.clear()
        capturedSubtitles.clear()
        activeVideoSessions.clear()
        loadState = BrowserLoadState.Idle
        lastFailure = null
        loadProgress = 0
        disabledCaptureLayers.clear()
        compatibilityBisectStep = null
        
        pageUrl = ""
        address = ""
        title = ""
        pageTitle = ""
        favicon = null
        
        webViewInstance?.let { view ->
            view.stopLoading()
            view.removeJavascriptInterface(bridgeName)
            view.webChromeClient = null
            view.webViewClient = android.webkit.WebViewClient()
            view.clearHistory()
            view.removeAllViews()
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            val wrapper = view.context as? android.content.MutableContextWrapper
            wrapper?.let { it.baseContext = it.applicationContext }
            view.destroy()
        }
        webViewInstance = null
    }
}
