package com.sirketadi.videocep.browser

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SiteCompatibilityStoreInstrumentedTest {
    private lateinit var store: SiteCompatibilityStore

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        store = SiteCompatibilityStore(context)
        store.clear()
    }

    @Test
    fun storesOnlyHostLevelCompatibilityData() {
        store.recordSuccess(
            url = "https://example.com/watch?id=secret#fragment",
            profileType = ProfileType.SAFE_BASELINE,
            disabledLayers = setOf(BrowserCaptureLayer.PASSIVE_PROBE),
            enabledLayersOverride = setOf(BrowserCaptureLayer.NETWORK_INTERCEPT),
            adblockEnabledOverride = false,
            blankRecoveryEnabledOverride = false,
        )

        val sameHost = store.get("https://example.com/another?token=value")
        assertEquals(ProfileType.SAFE_BASELINE, sameHost?.profileType)
        assertEquals(setOf(BrowserCaptureLayer.PASSIVE_PROBE), sameHost?.disabledLayers)
        assertEquals(
            setOf(BrowserCaptureLayer.NETWORK_INTERCEPT),
            sameHost?.enabledLayersOverride,
        )
        assertEquals(false, sameHost?.adblockEnabledOverride)
        assertEquals(false, sameHost?.blankRecoveryEnabledOverride)
        assertFalse(sameHost?.host.orEmpty().contains("secret"))
        assertNull(store.get("https://other.example/"))
    }
}
