package com.sirketadi.videocep.browser

sealed interface ExternalNavigationDecision {
    data object InWebView : ExternalNavigationDecision
    data object IntentScheme : ExternalNavigationDecision
    data class ExternalApp(val scheme: String) : ExternalNavigationDecision
    data class GestureRequired(val scheme: String?) : ExternalNavigationDecision
    data class Unsafe(val scheme: String?) : ExternalNavigationDecision
    data class Unsupported(val scheme: String?) : ExternalNavigationDecision
}

/** Pure URL-scheme policy used before any Android Intent is launched. */
object ExternalNavigationPolicy {
    private val externalSchemes = setOf(
        "mailto", "tel", "sms", "market", "tg", "whatsapp",
    )
    private val unsafeSchemes = setOf(
        "javascript", "file", "data", "content",
    )

    fun decide(url: String, hasGesture: Boolean): ExternalNavigationDecision {
        val scheme = url.substringBefore(':', missingDelimiterValue = "")
            .trim()
            .lowercase()
            .takeIf(String::isNotBlank)

        if (scheme == "http" || scheme == "https") {
            return ExternalNavigationDecision.InWebView
        }
        if (scheme in unsafeSchemes) {
            return ExternalNavigationDecision.Unsafe(scheme)
        }
        if (!hasGesture) {
            return ExternalNavigationDecision.GestureRequired(scheme)
        }
        if (scheme == "intent") {
            return ExternalNavigationDecision.IntentScheme
        }
        if (scheme in externalSchemes) {
            return ExternalNavigationDecision.ExternalApp(checkNotNull(scheme))
        }
        return ExternalNavigationDecision.Unsupported(scheme)
    }
}
