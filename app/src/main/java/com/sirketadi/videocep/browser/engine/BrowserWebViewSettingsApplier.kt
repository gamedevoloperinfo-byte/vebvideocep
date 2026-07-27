package com.sirketadi.videocep.browser.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import com.sirketadi.videocep.browser.BrowserCompatibilityProfile
import com.sirketadi.videocep.browser.ProfileType

@SuppressLint("SetJavaScriptEnabled")
object BrowserWebViewSettingsApplier {
    fun apply(
        context: Context,
        webView: WebView,
        profile: BrowserCompatibilityProfile,
        purpose: WebViewPurpose,
    ) {
        val desktop = profile.type == ProfileType.DESKTOP_COMPATIBILITY
        val defaultUa = WebSettings.getDefaultUserAgent(context)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = profile.mixedContent
            mediaPlaybackRequiresUserGesture = profile.mediaGesture
            setSupportMultipleWindows(purpose != WebViewPurpose.PREWARM)
            javaScriptCanOpenWindowsAutomatically = profile.jsPopup
            userAgentString = if (desktop) desktopUserAgent(defaultUa) else defaultUa
            useWideViewPort = desktop
            loadWithOverviewMode = desktop
            setSupportZoom(desktop)
            builtInZoomControls = desktop
            displayZoomControls = false
            textZoom = 100
            saveFormData = true
            setGeolocationEnabled(purpose != WebViewPurpose.PREWARM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, profile.thirdPartyCookie)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.setRendererPriorityPolicy(
                WebView.RENDERER_PRIORITY_BOUND,
                true,
            )
        }
    }

    fun mirrorParent(parent: WebView, popup: WebView) {
        val source = parent.settings
        popup.settings.apply {
            javaScriptEnabled = source.javaScriptEnabled
            domStorageEnabled = source.domStorageEnabled
            databaseEnabled = source.databaseEnabled
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = source.cacheMode
            userAgentString = source.userAgentString
            mixedContentMode = source.mixedContentMode
            mediaPlaybackRequiresUserGesture = source.mediaPlaybackRequiresUserGesture
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = source.javaScriptCanOpenWindowsAutomatically
            useWideViewPort = source.useWideViewPort
            loadWithOverviewMode = source.loadWithOverviewMode
            setGeolocationEnabled(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = source.safeBrowsingEnabled
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(
            popup,
            CookieManager.getInstance().acceptThirdPartyCookies(parent),
        )
    }

    private fun desktopUserAgent(defaultUa: String): String = defaultUa
        .replace(
            Regex("\\([^)]*Android[^)]*\\)"),
            "(Windows NT 10.0; Win64; x64)",
        )
        .replace(" Mobile", "")
        .replace("; wv", "")
}
