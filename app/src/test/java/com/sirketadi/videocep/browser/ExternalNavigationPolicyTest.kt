package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalNavigationPolicyTest {
    @Test
    fun `http and https remain in WebView`() {
        assertEquals(
            ExternalNavigationDecision.InWebView,
            ExternalNavigationPolicy.decide("https://example.com", false),
        )
        assertEquals(
            ExternalNavigationDecision.InWebView,
            ExternalNavigationPolicy.decide("http://example.com", false),
        )
    }

    @Test
    fun `unsafe schemes are rejected even with gesture`() {
        assertTrue(
            ExternalNavigationPolicy.decide("javascript:alert(1)", true) is
                ExternalNavigationDecision.Unsafe,
        )
        assertTrue(
            ExternalNavigationPolicy.decide("file:///sdcard/test", true) is
                ExternalNavigationDecision.Unsafe,
        )
    }

    @Test
    fun `external app requires user gesture`() {
        assertTrue(
            ExternalNavigationPolicy.decide("mailto:test@example.com", false) is
                ExternalNavigationDecision.GestureRequired,
        )
        assertEquals(
            ExternalNavigationDecision.ExternalApp("mailto"),
            ExternalNavigationPolicy.decide("mailto:test@example.com", true),
        )
    }

    @Test
    fun `intent is handled separately and unknown schemes are rejected`() {
        assertEquals(
            ExternalNavigationDecision.IntentScheme,
            ExternalNavigationPolicy.decide("intent://scan/#Intent;end", true),
        )
        assertTrue(
            ExternalNavigationPolicy.decide("unknown://value", true) is
                ExternalNavigationDecision.Unsupported,
        )
    }
}
