package com.sirketadi.videocep.browser

import android.webkit.WebView

interface BrowserClientDelegate {
    val sessionId: String
    val injectionScript: String
    val bridgeName: String
    val userAgent: String
    val requestContextStore: SiteRequestContextStore
    val facebookRequestContextRegistry: FacebookRequestContextRegistry
    val isActive: Boolean

    fun currentProfile(): BrowserCompatibilityProfile
    fun adBlockingEnabled(): Boolean
    fun captureLayerEnabled(layer: BrowserCaptureLayer): Boolean =
        currentProfile().allows(layer)
    fun desktopFallbackAllowed(): Boolean
    fun desktopFallbackUrl(): String

    fun onDesktopFallback(view: WebView, fallbackUrl: String, reason: String)
    fun onNavigationStarted(url: String)
    fun onPageChanged(url: String)
    fun onPageReset()
    fun onCandidate(candidate: MediaCandidate)
    fun onSubtitle(subtitle: MediaSubtitle)
    fun onHistoryUpdated(url: String, isReload: Boolean)
    fun onRendererCrash(view: WebView, didCrash: Boolean)
    fun onLoadStateChanged(state: BrowserLoadState)
    fun onMainFrameFailure(url: String, failure: BrowserFailure)
    fun onVisualReady(url: String)
    fun onProbeCountChanged(count: Int)
    fun onBlockedResource()
}
