package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserCompatibilityProfileTest {
    @Test
    fun `only desktop compatibility profile uses desktop user agent`() {
        ProfileType.entries.forEach { type ->
            val profile = BrowserCompatibilityRegistry.profileForType(type)
            assertEquals(
                type == ProfileType.DESKTOP_COMPATIBILITY,
                profile.uaMode == "desktop",
            )
        }
    }

    @Test
    fun `safe baseline disables all interception and automatic recovery`() {
        val profile = BrowserCompatibilityRegistry.SAFE_BASELINE

        assertTrue(profile.captureLayers.isEmpty())
        assertEquals("disabled", profile.adblockMode)
        assertFalse(profile.blankRecoveryEnabled)
        assertEquals("mobile", profile.uaMode)
        assertTrue(profile.thirdPartyCookie)
    }

    @Test
    fun `facebook starts with social mobile profile`() {
        val profile = BrowserCompatibilityRegistry.profileFor(
            "https://www.facebook.com/reel/123",
        )

        assertEquals(ProfileType.SOCIAL_MEDIA, profile.type)
        assertEquals("mobile", profile.uaMode)
        assertTrue(profile.allows(BrowserCaptureLayer.FACEBOOK_CONTEXT))
    }

    @Test
    fun `google uses lightweight profile`() {
        assertEquals(
            ProfileType.LIGHTWEIGHT,
            BrowserCompatibilityRegistry.profileFor(
                "https://www.google.com/search?q=video",
            ).type,
        )
    }
}
