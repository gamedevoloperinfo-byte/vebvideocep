package com.sirketadi.videocep.browser.engine

import android.content.Context
import android.content.MutableContextWrapper
import android.view.ContextThemeWrapper
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import com.sirketadi.videocep.browser.DebugLogger

enum class WebViewPurpose {
    MAIN_TAB,
    POPUP_HANDOFF,
    LOGIN_FLOW,
    RECOVERY,
    PREWARM,
}

data class WebViewProviderInfo(
    val packageName: String?,
    val versionName: String?,
)

sealed interface WebViewCreationResult {
    data class Success(
        val webView: WebView,
        val provider: WebViewProviderInfo,
    ) : WebViewCreationResult

    data class Failure(
        val provider: WebViewProviderInfo,
        val errorType: String,
        val safeMessage: String?,
    ) : WebViewCreationResult
}

/**
 * Central WebView constructor boundary.
 *
 * WebView provider/resource failures can happen before a renderer or page exists,
 * especially after an OS/WebView update. Such failures must never escape an
 * AndroidView factory and terminate the whole app.
 */
object BrowserWebViewFactory {
    fun currentProvider(context: Context): WebViewProviderInfo {
        val packageInfo = runCatching {
            WebViewCompat.getCurrentWebViewPackage(context.applicationContext)
        }.getOrNull()
        return WebViewProviderInfo(
            packageName = packageInfo?.packageName,
            versionName = packageInfo?.versionName,
        )
    }

    fun createSafely(
        context: Context,
        purpose: WebViewPurpose,
    ): WebViewCreationResult {
        val provider = currentProvider(context)
        if (provider.packageName.isNullOrBlank()) {
            // Package lookup may be transient on some OEM builds. Still attempt
            // construction inside the guarded boundary before declaring failure.
            DebugLogger.log(
                "WEBVIEW_PROVIDER_LOOKUP_EMPTY",
                "purpose=$purpose",
            )
        }

        return try {
            val webViewContext = when (purpose) {
                WebViewPurpose.MAIN_TAB,
                WebViewPurpose.RECOVERY,
                WebViewPurpose.POPUP_HANDOFF,
                WebViewPurpose.LOGIN_FLOW -> MutableContextWrapper(context)

                WebViewPurpose.PREWARM -> ContextThemeWrapper(
                    context.applicationContext,
                    android.R.style.Theme_Material_Light,
                )
            }
            WebViewCreationResult.Success(
                webView = WebView(webViewContext),
                provider = provider,
            )
        } catch (error: Throwable) {
            // Do not mask VM-level failures. Provider/resource/runtime failures are
            // converted into a visible browser error instead of killing the app.
            if (error is ThreadDeath || error is VirtualMachineError) throw error
            val root = generateSequence(error) { it.cause }.last()
            DebugLogger.log(
                "WEBVIEW_CONSTRUCTOR_FAILED",
                "purpose=$purpose | provider=${provider.packageName.orEmpty()} | " +
                    "version=${provider.versionName.orEmpty()} | type=${root.javaClass.name}",
            )
            WebViewCreationResult.Failure(
                provider = provider,
                errorType = root.javaClass.simpleName.ifBlank { error.javaClass.simpleName },
                safeMessage = root.message?.take(160),
            )
        }
    }

    /**
     * Kept for non-UI callers that already provide their own failure boundary.
     */
    fun create(
        context: Context,
        purpose: WebViewPurpose,
    ): WebView = when (val result = createSafely(context, purpose)) {
        is WebViewCreationResult.Success -> result.webView
        is WebViewCreationResult.Failure -> throw WebViewInitializationException(result)
    }
}

class WebViewInitializationException(
    val failure: WebViewCreationResult.Failure,
) : IllegalStateException(
    "WebView initialization failed: ${failure.errorType}",
)
