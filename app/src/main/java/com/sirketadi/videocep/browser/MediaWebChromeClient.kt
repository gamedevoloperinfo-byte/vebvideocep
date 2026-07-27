package com.sirketadi.videocep.browser

import android.os.Message
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import com.sirketadi.videocep.browser.engine.BrowserWebViewFactory
import com.sirketadi.videocep.browser.engine.WebViewCreationResult
import com.sirketadi.videocep.browser.engine.BrowserWebViewSettingsApplier
import com.sirketadi.videocep.browser.engine.WebViewPurpose
import android.webkit.PermissionRequest
import android.webkit.GeolocationPermissions
import android.webkit.ValueCallback
import android.net.Uri
import android.app.AlertDialog
import android.webkit.JsResult
import android.webkit.JsPromptResult
import android.graphics.Bitmap
import android.widget.FrameLayout
import android.widget.ProgressBar

class MediaWebChromeClient(
    private val context: android.content.Context,
    private val showCustomView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    private val hideCustomView: () -> Unit,
    private val openUserWindow: (String) -> Unit = {},
    private val onProgressChangedCb: (WebView, Int) -> Unit = { _, _ -> },
    private val onShowFileChooserCb: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean = { callback, _ -> callback.onReceiveValue(null); true },
    private val onPermissionRequestedCb: (PermissionRequest) -> Unit = { it.deny() },
    private val onGeolocationPermissionsShowPromptCb: (String, GeolocationPermissions.Callback) -> Unit = { origin, callback -> callback.invoke(origin, false, false) },
    private val onReceivedTitleCb: (String) -> Unit = {},
    private val onReceivedIconCb: (android.graphics.Bitmap) -> Unit = {}
) : WebChromeClient() {
    private var isCustomViewShowing = false

    override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (isCustomViewShowing) {
            callback.onCustomViewHidden()
            return
        }
        isCustomViewShowing = true
        showCustomView(view, callback)
    }

    override fun onHideCustomView() {
        if (!isCustomViewShowing) return
        isCustomViewShowing = false
        hideCustomView()
    }

    override fun onCreateWindow(
        view: WebView,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message,
    ): Boolean {
        if (!isUserGesture) return false
        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
        val popup = when (
            val creation = BrowserWebViewFactory.createSafely(
                view.context,
                WebViewPurpose.POPUP_HANDOFF,
            )
        ) {
            is WebViewCreationResult.Success -> creation.webView
            is WebViewCreationResult.Failure -> {
                DebugLogger.log(
                    "POPUP_WEBVIEW_CREATION_FAILED",
                    "provider=${creation.provider.packageName.orEmpty()} | " +
                        "version=${creation.provider.versionName.orEmpty()} | type=${creation.errorType}",
                )
                return false
            }
        }
        var handedOff = false
        fun handOff(url: String): Boolean {
            if (handedOff || (!url.startsWith("https://", true) && !url.startsWith("http://", true))) {
                return false
            }
            handedOff = true
            openUserWindow(url)
            popup.post { popup.destroy() }
            return true
        }
        BrowserWebViewSettingsApplier.mirrorParent(view, popup)
        popup.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(target: WebView, url: String): Boolean =
                handOff(url)

            override fun shouldOverrideUrlLoading(
                target: WebView,
                request: android.webkit.WebResourceRequest,
            ): Boolean = handOff(request.url.toString())

            override fun onPageStarted(target: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (!handOff(url)) super.onPageStarted(target, url, favicon)
            }

            override fun onRenderProcessGone(
                target: WebView,
                detail: android.webkit.RenderProcessGoneDetail,
            ): Boolean {
                (target.parent as? android.view.ViewGroup)?.removeView(target)
                runCatching { target.destroy() }
                DebugLogger.log(
                    "POPUP_RENDERER_GONE",
                    "didCrash=${detail.didCrash()}",
                )
                return true
            }
        }
        transport.webView = popup
        resultMsg.sendToTarget()
        return true
    }

    override fun onCloseWindow(window: WebView?) {
        super.onCloseWindow(window)
        window ?: return
        (window.parent as? android.view.ViewGroup)?.removeView(window)
        runCatching { window.destroy() }
    }

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        onProgressChangedCb(view, newProgress)
    }

    override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage): Boolean {
        if (consoleMessage.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
            DebugLogger.log("WEBVIEW_CONSOLE_ERROR", "source: ${consoleMessage.sourceId()}:${consoleMessage.lineNumber()} | message: ${consoleMessage.message()}")
        }
        return super.onConsoleMessage(consoleMessage)
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        if (request != null) {
            onPermissionRequestedCb(request)
        } else {
            super.onPermissionRequest(request)
        }
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) {
        if (origin != null && callback != null) {
            onGeolocationPermissionsShowPromptCb(origin, callback)
        } else {
            super.onGeolocationPermissionsShowPrompt(origin, callback)
        }
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        if (filePathCallback != null && fileChooserParams != null) {
            return onShowFileChooserCb(filePathCallback, fileChooserParams)
        }
        return super.onShowFileChooser(webView, filePathCallback, fileChooserParams)
    }

    override fun onJsAlert(
        view: WebView,
        url: String,
        message: String,
        result: JsResult
    ): Boolean {
        AlertDialog.Builder(view.context)
            .setTitle(url.take(30))
            .setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
            .setCancelable(false)
            .create()
            .show()
        return true
    }

    override fun onJsConfirm(
        view: WebView,
        url: String,
        message: String,
        result: JsResult
    ): Boolean {
        AlertDialog.Builder(view.context)
            .setTitle(url.take(30))
            .setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
            .setCancelable(false)
            .create()
            .show()
        return true
    }

    override fun onJsPrompt(
        view: WebView,
        url: String,
        message: String,
        defaultValue: String?,
        result: JsPromptResult
    ): Boolean {
        val input = android.widget.EditText(view.context)
        input.setText(defaultValue ?: "")
        AlertDialog.Builder(view.context)
            .setTitle(url.take(30))
            .setMessage(message)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm(input.text.toString()) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
            .setCancelable(false)
            .create()
            .show()
        return true
    }

    override fun getDefaultVideoPoster(): Bitmap? {
        // Return 1x1 transparent bitmap to prevent default grey play button placeholder
        return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.TRANSPARENT)
        }
    }

    override fun getVideoLoadingProgressView(): View? {
        val progressBar = ProgressBar(context)
        progressBar.isIndeterminate = true
        val frameLayout = FrameLayout(context)
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        )
        params.gravity = android.view.Gravity.CENTER
        frameLayout.addView(progressBar, params)
        return frameLayout
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
        super.onReceivedTitle(view, title)
        if (title != null) {
            onReceivedTitleCb(title)
        }
    }

    override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
        super.onReceivedIcon(view, icon)
        if (icon != null) {
            onReceivedIconCb(icon)
        }
    }
}
