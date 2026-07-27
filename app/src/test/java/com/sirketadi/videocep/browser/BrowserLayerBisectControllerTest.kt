package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserLayerBisectControllerTest {
    @Test
    fun `safe baseline starts with no layers adblock or recovery`() {
        val step = BrowserLayerBisectController.steps.first()

        assertEquals(0, step.index)
        assertTrue(step.enabledLayers.isEmpty())
        assertFalse(step.adBlockEnabled)
        assertFalse(step.blankRecoveryEnabled)
    }

    @Test
    fun `each next step is deterministic and final step enables full stack`() {
        var step = BrowserLayerBisectController.steps.first()
        while (BrowserLayerBisectController.next(step.index) != null) {
            step = BrowserLayerBisectController.next(step.index)!!
        }

        assertEquals(6, step.index)
        assertEquals(BrowserCaptureLayer.entries.toSet(), step.enabledLayers)
        assertTrue(step.adBlockEnabled)
        assertTrue(step.blankRecoveryEnabled)
        assertNull(BrowserLayerBisectController.next(step.index))
    }

    @Test
    fun `disabled layer set is exact complement`() {
        val step = BrowserLayerBisectController.steps.first { it.name == "PASSIVE_PROBE" }
        assertEquals(
            BrowserCaptureLayer.entries.toSet() - step.enabledLayers,
            BrowserLayerBisectController.disabledLayersFor(step),
        )
    }
}
