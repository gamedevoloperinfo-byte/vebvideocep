package com.sirketadi.videocep.browser

/**
 * Deterministic troubleshooting sequence used by debug tooling and tests.
 * Each step adds exactly one interception layer on top of the safe baseline.
 */
object BrowserLayerBisectController {
    data class Step(
        val index: Int,
        val name: String,
        val enabledLayers: Set<BrowserCaptureLayer>,
        val adBlockEnabled: Boolean,
        val blankRecoveryEnabled: Boolean,
    )

    val steps: List<Step> = listOf(
        Step(0, "SAFE_BASELINE", emptySet(), false, false),
        Step(1, "ADBLOCK", emptySet(), true, false),
        Step(2, "DOM_MEDIA", setOf(BrowserCaptureLayer.DOM_MEDIA), true, false),
        Step(
            3,
            "NETWORK_INTERCEPT",
            setOf(BrowserCaptureLayer.DOM_MEDIA, BrowserCaptureLayer.NETWORK_INTERCEPT),
            true,
            false,
        ),
        Step(
            4,
            "PASSIVE_PROBE",
            setOf(
                BrowserCaptureLayer.DOM_MEDIA,
                BrowserCaptureLayer.NETWORK_INTERCEPT,
                BrowserCaptureLayer.PASSIVE_PROBE,
            ),
            true,
            false,
        ),
        Step(
            5,
            "SERVICE_WORKER",
            setOf(
                BrowserCaptureLayer.DOM_MEDIA,
                BrowserCaptureLayer.NETWORK_INTERCEPT,
                BrowserCaptureLayer.PASSIVE_PROBE,
                BrowserCaptureLayer.SERVICE_WORKER,
            ),
            true,
            false,
        ),
        Step(
            6,
            "FULL_CAPTURE_AND_RECOVERY",
            BrowserCaptureLayer.entries.toSet(),
            true,
            true,
        ),
    )

    fun next(currentIndex: Int): Step? = steps.firstOrNull { it.index == currentIndex + 1 }

    fun disabledLayersFor(step: Step): Set<BrowserCaptureLayer> =
        BrowserCaptureLayer.entries.toSet() - step.enabledLayers
}
