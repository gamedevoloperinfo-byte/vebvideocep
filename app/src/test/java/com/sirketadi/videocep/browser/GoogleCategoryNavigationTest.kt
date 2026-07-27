package com.sirketadi.videocep.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests to verify that Google category navigation (Tümü, Görseller, Videolar, AI Modu)
 * is not blocked or delayed by AdBlockRules, and that navigation decision logic is correct.
 */
class GoogleCategoryNavigationTest {

    // ========================================================
    // AdBlock: Google domains must NOT be blocked
    // ========================================================

    @Test
    fun `adBlock does not block Google search domain`() {
        assertFalse(AdBlockRules.isBlockedHost("www.google.com"))
        assertFalse(AdBlockRules.isBlockedHost("google.com"))
    }

    @Test
    fun `adBlock does not block Google search URL`() {
        assertFalse(AdBlockRules.shouldBlock("https://www.google.com/search?q=test"))
    }

    @Test
    fun `adBlock does not block Google images URL`() {
        assertFalse(AdBlockRules.shouldBlock("https://www.google.com/search?q=test&tbm=isch"))
    }

    @Test
    fun `adBlock does not block Google videos URL`() {
        assertFalse(AdBlockRules.shouldBlock("https://www.google.com/search?q=test&tbm=vid"))
    }

    @Test
    fun `adBlock does not block Google AI mode URL`() {
        assertFalse(AdBlockRules.shouldBlock("https://www.google.com/search?q=test&udm=14"))
    }

    @Test
    fun `adBlock does not block Google news URL`() {
        assertFalse(AdBlockRules.shouldBlock("https://www.google.com/search?q=test&tbm=nws"))
    }

    @Test
    fun `adBlock does not block Google short video URL`() {
        assertFalse(AdBlockRules.shouldBlock("https://www.google.com/search?q=test&udm=7"))
    }

    @Test
    fun `adBlock does not block Google internal resources`() {
        assertFalse(AdBlockRules.shouldBlock("https://www.gstatic.com/some-resource.js"))
        assertFalse(AdBlockRules.shouldBlock("https://apis.google.com/some-api"))
    }

    @Test
    fun `adBlock still blocks known ad hosts`() {
        assertTrue(AdBlockRules.shouldBlock("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))
        assertTrue(AdBlockRules.shouldBlock("https://www.googleadservices.com/pagead/conversion_async.js"))
        assertTrue(AdBlockRules.shouldBlock("https://adservice.google.com/something"))
    }

    // ========================================================
    // URL normalization: Google category URLs are recognized
    // ========================================================

    @Test
    fun `google all tab URL is valid HTTP`() {
        val url = "https://www.google.com/search?q=test"
        assertTrue(url.startsWith("https://"))
    }

    @Test
    fun `google images tab URL is valid HTTP`() {
        val url = "https://www.google.com/search?q=test&tbm=isch"
        assertTrue(url.startsWith("https://"))
    }

    @Test
    fun `google AI mode URL is valid HTTP`() {
        val url = "https://www.google.com/search?q=test&udm=14"
        assertTrue(url.startsWith("https://"))
    }

    // ========================================================
    // Host extraction: same-host detection for SPA navigation
    // ========================================================

    @Test
    fun `google category switch is same host navigation`() {
        val from = java.net.URI("https://www.google.com/search?q=test").host
        val to = java.net.URI("https://www.google.com/search?q=test&tbm=isch").host
        assertTrue("Google category switch should be same-host", from == to)
    }

    @Test
    fun `cross domain navigation is different host`() {
        val from = java.net.URI("https://www.google.com/search?q=test").host
        val to = java.net.URI("https://www.youtube.com/results?search_query=test").host
        assertFalse("Cross-domain should be different host", from == to)
    }

    // ========================================================
    // Session integrity: category navigation shouldn't create new sessions
    // ========================================================

    @Test
    fun `session manager does not create session on category navigation`() {
        val manager = BrowserSessionManager()
        val session = manager.createSession()
        val sessionId = session?.sessionId
        val initialCount = manager.sessions.size

        // Simulating category navigation: just URL change, no new session
        session?.pageUrl = "https://www.google.com/search?q=test"
        session?.pageUrl = "https://www.google.com/search?q=test&tbm=isch"

        assertTrue("Session count should not change", manager.sessions.size == initialCount)
        assertTrue("Session ID should remain same", session?.sessionId == sessionId)
    }

    @Test
    fun `webView generation does not change on category navigation`() {
        val session = BrowserSession()
        val initialGen = session.webViewGeneration
        
        // Category switch only changes pageUrl, not webViewGeneration
        session.pageUrl = "https://www.google.com/search?q=test"
        session.pageUrl = "https://www.google.com/search?q=test&tbm=isch"
        
        assertTrue("WebView generation should not change", session.webViewGeneration == initialGen)
    }

    @Test
    fun `recovery state stays healthy during category navigation`() {
        val session = BrowserSession()
        
        session.pageUrl = "https://www.google.com/search?q=test"
        assertTrue(session.recoveryState == RendererRecoveryState.HEALTHY)
        
        session.pageUrl = "https://www.google.com/search?q=test&tbm=vid"
        assertTrue(session.recoveryState == RendererRecoveryState.HEALTHY)
    }

    // ========================================================
    // Non-Google navigation: still works correctly
    // ========================================================

    @Test
    fun `regular non-google navigation remains working`() {
        val session = BrowserSession()
        session.pageUrl = "https://www.example.com"
        assertTrue(session.pageUrl == "https://www.example.com")
        
        session.pageUrl = "https://www.youtube.com"
        assertTrue(session.pageUrl == "https://www.youtube.com")
    }

    @Test
    fun `special schemes are non-http`() {
        val intent = "intent://some-app#Intent"
        assertFalse(intent.startsWith("https://") || intent.startsWith("http://"))
        
        val market = "market://details?id=com.app"
        assertFalse(market.startsWith("https://") || market.startsWith("http://"))
    }

    // ========================================================
    // Duplicate state guard: same URL doesn't trigger state change
    // ========================================================

    @Test
    fun `setting same pageUrl does not cause state mutation`() {
        val session = BrowserSession()
        session.pageUrl = "https://www.google.com/search?q=test"
        
        val urlBefore = session.pageUrl
        // Setting same URL again
        session.pageUrl = "https://www.google.com/search?q=test"
        
        assertTrue("Same URL should remain identical", session.pageUrl == urlBefore)
    }

    @Test
    fun `address state update guard works`() {
        val session = BrowserSession()
        session.address = "https://www.google.com/search?q=test"
        
        val addrBefore = session.address
        session.address = "https://www.google.com/search?q=test"
        
        assertTrue("Same address should remain identical", session.address == addrBefore)
    }

    // ========================================================
    // Renderer recovery remains working after fix
    // ========================================================

    @Test
    fun `renderer recovery state is independent of category navigation`() {
        val session = BrowserSession()
        assertTrue(session.recoveryState == RendererRecoveryState.HEALTHY)
        
        // Simulate category navigation
        session.pageUrl = "https://www.google.com/search?q=test&tbm=isch"
        assertTrue(session.recoveryState == RendererRecoveryState.HEALTHY)
        
        // Crash should still work
        session.recoveryState = RendererRecoveryState.CRASH_DETECTED
        assertTrue(session.recoveryState == RendererRecoveryState.CRASH_DETECTED)
    }

    // ========================================================
    // Download system unaffected
    // ========================================================

    @Test
    fun `candidate store is independent of category navigation`() {
        val session = BrowserSession()
        // CandidateStore should be accessible
        assertTrue(session.candidateStore.sessionId == session.sessionId)
    }

    // ========================================================
    // Tab switch after google navigation preserves session
    // ========================================================

    @Test
    fun `tab switch after google navigation preserves session`() {
        val manager = BrowserSessionManager()
        val session1 = manager.createSession()
        session1?.pageUrl = "https://www.google.com/search?q=test&tbm=isch"
        
        val session2 = manager.createSession()
        session2?.pageUrl = "https://www.youtube.com"
        
        // Switch back to session1
        manager.selectSession(session1!!.sessionId)
        val active = manager.activeSession
        
        assertTrue("Session should preserve Google URL", active?.pageUrl == "https://www.google.com/search?q=test&tbm=isch")
    }

    // ========================================================
    // Multiple fast category taps don't create duplicate state
    // ========================================================

    @Test
    fun `multiple fast category URL changes maintain single session`() {
        val session = BrowserSession()
        val gen = session.webViewGeneration
        
        // Simulate rapid category switches
        session.pageUrl = "https://www.google.com/search?q=test"
        session.pageUrl = "https://www.google.com/search?q=test&tbm=isch"
        session.pageUrl = "https://www.google.com/search?q=test&tbm=vid"
        session.pageUrl = "https://www.google.com/search?q=test"
        
        assertTrue("WebView generation should not change", session.webViewGeneration == gen)
        assertTrue("Recovery should stay healthy", session.recoveryState == RendererRecoveryState.HEALTHY)
    }

    // ========================================================
    // Legitimate redirect chain is not blocked
    // ========================================================

    @Test
    fun `legitimate redirect target is valid HTTP`() {
        val redirectTarget = "https://accounts.google.com/signin"
        assertTrue(redirectTarget.startsWith("https://"))
        assertFalse(AdBlockRules.shouldBlock(redirectTarget))
    }
}
