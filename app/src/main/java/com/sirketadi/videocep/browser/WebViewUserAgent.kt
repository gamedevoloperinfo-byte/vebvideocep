package com.sirketadi.videocep.browser

object WebViewUserAgent {
    private val chromiumVersion = Regex("""\b(?:Chrome|Chromium)/([0-9.]+)""", RegexOption.IGNORE_CASE)

    /**
     * Builds a desktop-compatible identity without inventing a browser version.
     * The version always comes from the installed WebView implementation.
     */
    fun forDesktopCompatibility(currentUserAgent: String): String {
        val version = chromiumVersion.find(currentUserAgent)?.groupValues?.getOrNull(1)
            ?: return currentUserAgent
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/$version Safari/537.36"
    }
}
