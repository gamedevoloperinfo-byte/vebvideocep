package com.sirketadi.videocep

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device/emulator smoke coverage for the exact regression reported by the user:
 * the first shortcut tap must not terminate MainActivity even when WebView
 * construction or provider initialization fails.
 */
@RunWith(AndroidJUnit4::class)
class WebViewFirstOpenSmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun facebookFirstOpen_keepsActivityAlive() {
        composeRule.onNodeWithText("Facebook").performClick()
        composeRule.waitForIdle()

        assertFalse(composeRule.activity.isFinishing)
        assertFalse(composeRule.activity.isDestroyed)
    }

    @Test
    fun installedArtifact_targetsApi36() {
        assertEquals(36, composeRule.activity.applicationInfo.targetSdkVersion)
    }
}
