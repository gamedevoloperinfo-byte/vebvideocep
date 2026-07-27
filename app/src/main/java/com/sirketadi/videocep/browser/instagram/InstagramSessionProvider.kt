package com.sirketadi.videocep.browser.instagram

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import com.sirketadi.videocep.browser.SiteRequestContextStore
import java.net.URI

data class InstagramRequestContext(
    val userAgent: String,
    val cookies: String?,
    val csrfToken: String?,
    val appId: String?,
    val asbdId: String?,
    val referer: String,
    val authenticated: Boolean,
    val capturedAt: Long,
) {
    fun headersForPage(targetUrl: String): Map<String, String> {
        if (!isInstagramPageHost(targetUrl)) return baseHeaders(targetUrl)
        return baseHeaders(targetUrl).toMutableMap().apply {
            cookies?.takeIf(String::isNotBlank)?.let { put("Cookie", it) }
            csrfToken?.takeIf(String::isNotBlank)?.let { put("X-CSRFToken", it) }
            appId?.takeIf(String::isNotBlank)?.let { put("X-IG-App-ID", it) }
            asbdId?.takeIf(String::isNotBlank)?.let { put("X-ASBD-ID", it) }
            put("X-Requested-With", "XMLHttpRequest")
        }
    }

    /**
     * Inline DASH manifests usually resolve to cdninstagram/fbcdn segment URLs.
     * Instagram page cookies are deliberately not copied to those hosts. Signed
     * CDN URLs and target-host CookieManager cookies are handled per direct URL.
     */
    fun headersForManifestSegments(): Map<String, String> = linkedMapOf(
        "User-Agent" to userAgent,
        "Referer" to referer,
        "Origin" to "https://www.instagram.com",
    )

    fun headersForMedia(targetUrl: String, targetCookies: String? = null): Map<String, String> {
        if (!isInstagramMediaHost(targetUrl)) return emptyMap()
        return baseHeaders(targetUrl).toMutableMap().apply {
            targetCookies?.takeIf(String::isNotBlank)?.let { put("Cookie", it) }
        }
    }

    private fun baseHeaders(targetUrl: String): Map<String, String> = linkedMapOf(
        "User-Agent" to userAgent,
        "Referer" to referer,
    ).apply {
        if (isInstagramPageHost(targetUrl) || isInstagramMediaHost(targetUrl)) {
            put("Origin", "https://www.instagram.com")
        }
    }

    companion object {
        fun isInstagramPageHost(url: String): Boolean {
            val host = hostOf(url)
            return host == "instagram.com" || host.endsWith(".instagram.com")
        }

        fun isInstagramMediaHost(url: String): Boolean {
            val host = hostOf(url)
            return host == "cdninstagram.com" ||
                host.endsWith(".cdninstagram.com") ||
                host == "fbcdn.net" ||
                host.endsWith(".fbcdn.net")
        }

        private fun hostOf(url: String): String =
            runCatching { URI(url).host.orEmpty().lowercase() }.getOrDefault("")
    }
}

class InstagramSessionProvider(
    private val appContext: Context,
    private val userAgentProvider: () -> String? = { null },
    private val contextStoreProvider: () -> SiteRequestContextStore? = { null },
    private val cookieManager: CookieManager = CookieManager.getInstance(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun publicContext(
        referer: String = "https://www.instagram.com/",
    ): InstagramRequestContext = InstagramRequestContext(
        userAgent = userAgentProvider()
            ?.takeIf(String::isNotBlank)
            ?: WebSettings.getDefaultUserAgent(appContext),
        cookies = null,
        csrfToken = null,
        appId = PUBLIC_WEB_APP_ID,
        asbdId = null,
        referer = referer,
        authenticated = false,
        capturedAt = clock(),
    )

    fun currentContext(
        referer: String = "https://www.instagram.com/",
    ): InstagramRequestContext {
        val captured = contextStoreProvider()
            ?.snapshot(referer, SiteRequestContextStore.DEFAULT_CONTEXT_TTL_MS)
            .orEmpty()
        val cookies = runCatching { cookieManager.getCookie(referer) }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
        val cookieMap = parseCookies(cookies)
        val userAgent = userAgentProvider()
            ?.takeIf(String::isNotBlank)
            ?: WebSettings.getDefaultUserAgent(appContext)
        val csrf = captured.header("x-csrftoken")
            ?: captured.header("x-csrf-token")
            ?: cookieMap["csrftoken"]
        return InstagramRequestContext(
            userAgent = userAgent,
            cookies = cookies,
            csrfToken = csrf,
            appId = captured.header("x-ig-app-id") ?: PUBLIC_WEB_APP_ID,
            asbdId = captured.header("x-asbd-id"),
            referer = referer,
            authenticated = cookieMap["sessionid"].isNullOrBlank().not(),
            capturedAt = clock(),
        )
    }

    fun targetCookies(url: String): String? {
        if (!InstagramRequestContext.isInstagramPageHost(url) &&
            !InstagramRequestContext.isInstagramMediaHost(url)
        ) return null
        return runCatching { cookieManager.getCookie(url) }
            .getOrNull()
            ?.takeIf(String::isNotBlank)
    }

    fun clearInstagramSession() {
        val origins = listOf(
            "https://www.instagram.com/",
            "https://instagram.com/",
            "https://m.instagram.com/",
        )
        val cookieNames = origins.asSequence()
            .flatMap { origin ->
                parseCookies(runCatching { cookieManager.getCookie(origin) }.getOrNull())
                    .keys
                    .asSequence()
            }
            .toSet()
        origins.forEach { origin ->
            cookieNames.forEach { name ->
                cookieManager.setCookie(origin, "$name=; Max-Age=0; Path=/; Secure; SameSite=Lax")
                cookieManager.setCookie(
                    origin,
                    "$name=; Max-Age=0; Path=/; Domain=.instagram.com; Secure; SameSite=Lax",
                )
            }
        }
        cookieManager.flush()
        contextStoreProvider()?.clearFor("https://www.instagram.com/")
    }

    private fun parseCookies(value: String?): Map<String, String> = value
        .orEmpty()
        .split(';')
        .map(String::trim)
        .filter { '=' in it }
        .associate { it.substringBefore('=').trim().lowercase() to it.substringAfter('=').trim() }

    private fun Map<String, String>.header(name: String): String? =
        entries.firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value
            ?.takeIf(String::isNotBlank)

    private companion object {
        // Public web app identifier is only a fallback. Dynamically observed
        // values always take precedence and the value is never treated as a secret.
        const val PUBLIC_WEB_APP_ID = "936619743392459"
    }
}
