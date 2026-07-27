package com.sirketadi.videocep.browser

import android.webkit.WebSettings

enum class ProfileType {
    DEFAULT_MOBILE,
    LIGHTWEIGHT,
    SOCIAL_MEDIA,
    DESKTOP_COMPATIBILITY,
    LEGACY_MEDIA,
    SAFE_RECOVERY,
    SAFE_BASELINE,
}

data class BrowserCompatibilityProfile(
    val type: ProfileType,
    val uaMode: String,
    val mixedContent: Int,
    val thirdPartyCookie: Boolean,
    val jsPopup: Boolean,
    val mediaGesture: Boolean,
    val captureLayers: Set<BrowserCaptureLayer>,
    val adblockMode: String,
    val cleartextMode: Boolean,
    val blankDelay: Long,
    val recoveryPolicy: String,
) {
    fun allows(layer: BrowserCaptureLayer): Boolean = layer in captureLayers
    val blankRecoveryEnabled: Boolean
        get() = recoveryPolicy != "none"
}

object BrowserCompatibilityRegistry {
    private val PASSIVE_CAPTURE = setOf(
        BrowserCaptureLayer.NETWORK_INTERCEPT,
        BrowserCaptureLayer.DOM_MEDIA,
        BrowserCaptureLayer.PASSIVE_PROBE,
        BrowserCaptureLayer.SERVICE_WORKER,
    )

    private val SOCIAL_CAPTURE = PASSIVE_CAPTURE + setOf(
        BrowserCaptureLayer.FETCH_XHR,
        BrowserCaptureLayer.FACEBOOK_CONTEXT,
    )

    val DEFAULT = BrowserCompatibilityProfile(
        type = ProfileType.DEFAULT_MOBILE,
        uaMode = "mobile",
        mixedContent = WebSettings.MIXED_CONTENT_NEVER_ALLOW,
        thirdPartyCookie = false,
        jsPopup = true,
        mediaGesture = true,
        captureLayers = PASSIVE_CAPTURE,
        adblockMode = "enabled",
        cleartextMode = false,
        blankDelay = 3_500L,
        recoveryPolicy = "standard",
    )

    val SOCIAL_MEDIA = BrowserCompatibilityProfile(
        type = ProfileType.SOCIAL_MEDIA,
        uaMode = "mobile",
        mixedContent = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE,
        thirdPartyCookie = true,
        jsPopup = true,
        mediaGesture = false,
        captureLayers = SOCIAL_CAPTURE,
        adblockMode = "disabled",
        cleartextMode = false,
        blankDelay = 6_000L,
        recoveryPolicy = "standard",
    )

    val LEGACY_MEDIA = BrowserCompatibilityProfile(
        type = ProfileType.LEGACY_MEDIA,
        uaMode = "mobile",
        mixedContent = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE,
        thirdPartyCookie = true,
        jsPopup = true,
        mediaGesture = false,
        captureLayers = PASSIVE_CAPTURE,
        adblockMode = "relaxed",
        cleartextMode = false,
        blankDelay = 5_000L,
        recoveryPolicy = "standard",
    )

    val LIGHTWEIGHT = BrowserCompatibilityProfile(
        type = ProfileType.LIGHTWEIGHT,
        uaMode = "mobile",
        mixedContent = WebSettings.MIXED_CONTENT_NEVER_ALLOW,
        thirdPartyCookie = true,
        jsPopup = true,
        mediaGesture = true,
        captureLayers = setOf(BrowserCaptureLayer.NETWORK_INTERCEPT),
        adblockMode = "relaxed",
        cleartextMode = false,
        blankDelay = 5_000L,
        recoveryPolicy = "standard",
    )

    val DESKTOP_COMPATIBILITY = BrowserCompatibilityProfile(
        type = ProfileType.DESKTOP_COMPATIBILITY,
        uaMode = "desktop",
        mixedContent = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE,
        thirdPartyCookie = true,
        jsPopup = true,
        mediaGesture = false,
        captureLayers = PASSIVE_CAPTURE,
        adblockMode = "relaxed",
        cleartextMode = false,
        blankDelay = 5_000L,
        recoveryPolicy = "standard",
    )

    val SAFE_RECOVERY = BrowserCompatibilityProfile(
        type = ProfileType.SAFE_RECOVERY,
        uaMode = "mobile",
        mixedContent = WebSettings.MIXED_CONTENT_NEVER_ALLOW,
        thirdPartyCookie = true,
        jsPopup = true,
        mediaGesture = true,
        captureLayers = setOf(BrowserCaptureLayer.NETWORK_INTERCEPT),
        adblockMode = "disabled",
        cleartextMode = false,
        blankDelay = 8_000L,
        recoveryPolicy = "none",
    )

    /** Pure WebView compatibility baseline used to isolate app interception faults. */
    val SAFE_BASELINE = BrowserCompatibilityProfile(
        type = ProfileType.SAFE_BASELINE,
        uaMode = "mobile",
        mixedContent = WebSettings.MIXED_CONTENT_NEVER_ALLOW,
        thirdPartyCookie = true,
        jsPopup = true,
        mediaGesture = true,
        captureLayers = emptySet(),
        adblockMode = "disabled",
        cleartextMode = false,
        blankDelay = 10_000L,
        recoveryPolicy = "none",
    )

    private val domainMap: Map<String, BrowserCompatibilityProfile> = mapOf(
        "facebook.com" to SOCIAL_MEDIA,
        "instagram.com" to SOCIAL_MEDIA,
        "vimeo.com" to LEGACY_MEDIA,
        "google.com" to LIGHTWEIGHT,
    )

    fun profileFor(url: String): BrowserCompatibilityProfile {
        val host = extractHost(url) ?: return DEFAULT
        return profileForHost(host)
    }

    fun profileForType(type: ProfileType): BrowserCompatibilityProfile = when (type) {
        ProfileType.DEFAULT_MOBILE -> DEFAULT
        ProfileType.LIGHTWEIGHT -> LIGHTWEIGHT
        ProfileType.SOCIAL_MEDIA -> SOCIAL_MEDIA
        ProfileType.DESKTOP_COMPATIBILITY -> DESKTOP_COMPATIBILITY
        ProfileType.LEGACY_MEDIA -> LEGACY_MEDIA
        ProfileType.SAFE_RECOVERY -> SAFE_RECOVERY
        ProfileType.SAFE_BASELINE -> SAFE_BASELINE
    }

    fun profileForHost(host: String): BrowserCompatibilityProfile {
        val normalized = host.lowercase()
        domainMap[normalized]?.let { return it }
        parentDomains(normalized).forEach { parent ->
            domainMap[parent]?.let { return it }
        }
        return DEFAULT
    }

    private fun extractHost(url: String): String? = runCatching {
        java.net.URI(url).host?.lowercase()
    }.getOrNull()

    private fun parentDomains(host: String): Sequence<String> = sequence {
        var current = host
        while (current.contains('.')) {
            current = current.substringAfter('.')
            yield(current)
        }
    }
}
