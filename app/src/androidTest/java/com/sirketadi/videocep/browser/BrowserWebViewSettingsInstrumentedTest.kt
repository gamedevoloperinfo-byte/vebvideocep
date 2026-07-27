package com.sirketadi.videocep.browser

import android.view.ContextThemeWrapper
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sirketadi.videocep.browser.engine.BrowserWebViewSettingsApplier
import com.sirketadi.videocep.browser.engine.WebViewPurpose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserWebViewSettingsInstrumentedTest {
    @Test
    fun safeBaselineUsesRealMobileUaAndThirdPartyCookies() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val context = ContextThemeWrapper(targetContext, android.R.style.Theme_Material_Light)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val webView = WebView(context)
            try {
                BrowserWebViewSettingsApplier.apply(
                    context,
                    webView,
                    BrowserCompatibilityRegistry.SAFE_BASELINE,
                    WebViewPurpose.MAIN_TAB,
                )
                assertEquals(
                    WebSettings.getDefaultUserAgent(context),
                    webView.settings.userAgentString,
                )
                assertFalse(webView.settings.userAgentString.contains("Windows NT"))
                assertTrue(CookieManager.getInstance().acceptThirdPartyCookies(webView))
            } finally {
                webView.destroy()
            }
        }
    }

    @Test
    fun onlyDesktopProfileReceivesDesktopUa() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val context = ContextThemeWrapper(targetContext, android.R.style.Theme_Material_Light)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val webView = WebView(context)
            try {
                BrowserWebViewSettingsApplier.apply(
                    context,
                    webView,
                    BrowserCompatibilityRegistry.DESKTOP_COMPATIBILITY,
                    WebViewPurpose.MAIN_TAB,
                )
                assertTrue(webView.settings.userAgentString.contains("Windows NT"))
                assertFalse(webView.settings.userAgentString.contains(" Mobile"))
            } finally {
                webView.destroy()
            }
        }
    }
}
