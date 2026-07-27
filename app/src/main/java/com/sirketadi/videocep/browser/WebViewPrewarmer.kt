package com.sirketadi.videocep.browser

import android.content.Context
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.sirketadi.videocep.browser.engine.BrowserWebViewFactory
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight provider warm-up using public APIs only.
 *
 * Do not instantiate and destroy a hidden WebView at application startup. On
 * some OEM/Android combinations a provider/resource failure during that hidden
 * constructor can poison the first visible browser launch and makes diagnosis
 * much harder. The first real WebView is created inside a guarded UI boundary.
 */
object WebViewPrewarmer {
    private val started = AtomicBoolean(false)

    fun prewarm(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val applicationContext = context.applicationContext
        val provider = BrowserWebViewFactory.currentProvider(applicationContext)
        DebugLogger.log(
            "WEBVIEW_PROVIDER_DETECTED",
            "package=${provider.packageName.orEmpty()} | version=${provider.versionName.orEmpty()}",
        )
        if (provider.packageName.isNullOrBlank()) {
            started.set(false)
            return
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.START_SAFE_BROWSING)) {
            runCatching {
                WebViewCompat.startSafeBrowsing(applicationContext) { success ->
                    DebugLogger.log(
                        "WEBVIEW_SAFE_BROWSING_INIT",
                        "success=$success | provider=${provider.packageName.orEmpty()}",
                    )
                }
            }.onFailure {
                DebugLogger.log(
                    "WEBVIEW_SAFE_BROWSING_INIT_FAILED",
                    "type=${it.javaClass.simpleName}",
                )
            }
        }
    }
}
