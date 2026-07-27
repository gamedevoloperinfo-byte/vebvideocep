package com.sirketadi.videocep.browser

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal interface BrowserCookieStore {
    fun get(url: String): String?
    fun set(url: String, cookie: String)
}

private class AndroidBrowserCookieStore(
    private val manager: CookieManager = CookieManager.getInstance(),
) : BrowserCookieStore {
    override fun get(url: String): String? = manager.getCookie(url)

    override fun set(url: String, cookie: String) {
        manager.setCookie(url, cookie, null)
    }
}

internal class WebViewCookieJar(
    private val store: BrowserCookieStore = AndroidBrowserCookieStore(),
) : CookieJar {
    private val responseCookies = ConcurrentHashMap<String, Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val now = System.currentTimeMillis()
        cookies.forEach { cookie ->
            val key = cookieKey(cookie)
            if (cookie.expiresAt <= now) {
                responseCookies.remove(key)
            } else {
                responseCookies[key] = cookie
            }
            runCatching { store.set(url.toString(), cookie.toString()) }
        }
        pruneExpired(now)
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        pruneExpired(now)
        val byIdentity = linkedMapOf<String, Cookie>()
        runCatching { store.get(url.toString()) }
            .getOrNull()
            .orEmpty()
            .split(';')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .mapNotNull { Cookie.parse(url, it) }
            .forEach { byIdentity[cookieKey(it)] = it }

        responseCookies.values
            .filter { it.expiresAt > now && it.matches(url) }
            .forEach { byIdentity[cookieKey(it)] = it }
        return byIdentity.values.toList()
    }

    private fun pruneExpired(now: Long) {
        responseCookies.entries.removeIf { it.value.expiresAt <= now }
    }

    private fun cookieKey(cookie: Cookie) = listOf(cookie.name, cookie.domain, cookie.path).joinToString("|")
}

object MediaHttpClientFactory {
    fun create(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .cookieJar(WebViewCookieJar())
        .addInterceptor(MediaCompatibilityInterceptor())
        .build()
}
