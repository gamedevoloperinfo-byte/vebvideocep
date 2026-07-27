package com.sirketadi.videocep.browser

import org.json.JSONArray
import org.json.JSONObject

object BrowserDiagnostics {
    fun snapshot(
        session: BrowserSession,
        profile: BrowserCompatibilityProfile,
    ): BrowserDiagnosticsSnapshot = BrowserDiagnosticsSnapshot(
        sessionId = session.sessionId,
        url = session.webViewInstance?.url ?: session.pageUrl,
        profile = profile.type,
        loadState = session.loadState.javaClass.simpleName,
        captureLayers = profile.captureLayers - session.disabledCaptureLayers,
        probeCount = session.responseProbeCount,
        blockedResourceCount = session.blockedResourceCount,
        rendererRecoveryAttempts = session.rendererRecoveryAttemptCount,
        navigationId = session.currentNavigationId,
        webViewVersion = runCatching {
            android.webkit.WebView.getCurrentWebViewPackage()?.versionName
        }.getOrNull(),
    )

    fun toSafeJson(snapshot: BrowserDiagnosticsSnapshot): String = JSONObject().apply {
        put("sessionId", snapshot.sessionId)
        put("url", sanitizeUrl(snapshot.url))
        put("profile", snapshot.profile.name)
        put("loadState", snapshot.loadState)
        put("captureLayers", JSONArray(snapshot.captureLayers.map(BrowserCaptureLayer::name)))
        put("probeCount", snapshot.probeCount)
        put("blockedResourceCount", snapshot.blockedResourceCount)
        put("rendererRecoveryAttempts", snapshot.rendererRecoveryAttempts)
        put("navigationId", snapshot.navigationId)
        put("webViewVersion", snapshot.webViewVersion ?: JSONObject.NULL)
        put("timestamp", snapshot.timestamp)
    }.toString(2)

    private fun sanitizeUrl(url: String): String = runCatching {
        val uri = java.net.URI(url)
        java.net.URI(
            uri.scheme,
            null,
            uri.host,
            uri.port,
            uri.path,
            null,
            null,
        ).toString()
    }.getOrElse { url.substringBefore('?').substringBefore('#') }
}
