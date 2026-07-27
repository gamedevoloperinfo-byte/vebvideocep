package com.sirketadi.videocep.browser

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.webkit.WebView

object WebViewFrameCapture {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun capture(view: WebView, callback: (BlankFrameAnalysis?) -> Unit) {
        val activity = view.context.findActivity()
        if (
            activity == null ||
            !view.isAttachedToWindow ||
            view.width <= 0 ||
            view.height <= 0
        ) {
            callback(null)
            return
        }

        val location = IntArray(2)
        view.getLocationInWindow(location)
        val decor = activity.window.decorView
        val sourceRect = Rect(
            location[0].coerceAtLeast(0),
            location[1].coerceAtLeast(0),
            (location[0] + view.width).coerceAtMost(decor.width),
            (location[1] + view.height).coerceAtMost(decor.height)
        )
        if (sourceRect.width() <= 0 || sourceRect.height() <= 0) {
            callback(null)
            return
        }

        val scale = minOf(
            1f,
            MAX_CAPTURE_WIDTH.toFloat() / sourceRect.width(),
            MAX_CAPTURE_HEIGHT.toFloat() / sourceRect.height()
        )
        val bitmap = Bitmap.createBitmap(
            (sourceRect.width() * scale).toInt().coerceAtLeast(1),
            (sourceRect.height() * scale).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        try {
            PixelCopy.request(
                activity.window,
                sourceRect,
                bitmap,
                { result ->
                    if (result != PixelCopy.SUCCESS) {
                        bitmap.recycle()
                        callback(null)
                        return@request
                    }
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    bitmap.recycle()
                    callback(BlankFrameAnalyzer.analyze(pixels))
                },
                mainHandler
            )
        } catch (_: IllegalArgumentException) {
            bitmap.recycle()
            callback(null)
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private const val MAX_CAPTURE_WIDTH = 120
    private const val MAX_CAPTURE_HEIGHT = 240
}
