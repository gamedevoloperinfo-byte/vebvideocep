package com.sirketadi.videocep.browser

import kotlin.math.sqrt

data class BlankFrameAnalysis(
    val isVisuallyBlank: Boolean,
    val nearWhiteRatio: Double,
    val averageLuminance: Double,
    val luminanceDeviation: Double,
    val sampledPixelCount: Int
)

/**
 * Detects a genuinely empty, light WebView frame from rendered pixels instead
 * of guessing from DOM nodes that may exist while remaining invisible.
 */
object BlankFrameAnalyzer {
    private const val NEAR_WHITE_LUMINANCE = 245
    private const val MIN_NEAR_WHITE_RATIO = 0.980
    private const val MIN_AVERAGE_LUMINANCE = 245.0
    private const val MAX_LUMINANCE_DEVIATION = 8.0

    fun analyze(argbPixels: IntArray, sampleStride: Int = 1): BlankFrameAnalysis {
        require(sampleStride > 0)
        if (argbPixels.isEmpty()) {
            return BlankFrameAnalysis(false, 0.0, 0.0, 0.0, 0)
        }

        var sampled = 0
        var nearWhite = 0
        var luminanceSum = 0.0
        var luminanceSquareSum = 0.0
        var index = 0
        while (index < argbPixels.size) {
            val color = argbPixels[index]
            val red = color shr 16 and 0xff
            val green = color shr 8 and 0xff
            val blue = color and 0xff
            val luminance = (red * 299 + green * 587 + blue * 114) / 1000
            if (luminance >= NEAR_WHITE_LUMINANCE) nearWhite++
            luminanceSum += luminance
            luminanceSquareSum += luminance.toDouble() * luminance
            sampled++
            index += sampleStride
        }

        val average = luminanceSum / sampled
        val variance = (luminanceSquareSum / sampled - average * average).coerceAtLeast(0.0)
        val deviation = sqrt(variance)
        val nearWhiteRatio = nearWhite.toDouble() / sampled
        return BlankFrameAnalysis(
            isVisuallyBlank =
                nearWhiteRatio >= MIN_NEAR_WHITE_RATIO &&
                    average >= MIN_AVERAGE_LUMINANCE &&
                    deviation <= MAX_LUMINANCE_DEVIATION,
            nearWhiteRatio = nearWhiteRatio,
            averageLuminance = average,
            luminanceDeviation = deviation,
            sampledPixelCount = sampled
        )
    }
}
