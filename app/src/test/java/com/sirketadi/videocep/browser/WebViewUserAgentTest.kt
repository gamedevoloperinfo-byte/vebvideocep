package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class WebViewUserAgentTest {
    @Test
    fun `desktop compatibility keeps installed Chromium version`() {
        val mobile =
            "Mozilla/5.0 (Linux; Android 16; Device) AppleWebKit/537.36 " +
                "Chrome/138.0.7204.45 Mobile Safari/537.36"

        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/138.0.7204.45 Safari/537.36",
            WebViewUserAgent.forDesktopCompatibility(mobile),
        )
    }

    @Test
    fun `desktop compatibility leaves unknown browser identity unchanged`() {
        val unknown = "ExampleBrowser/1.0"

        assertEquals(unknown, WebViewUserAgent.forDesktopCompatibility(unknown))
    }
}
