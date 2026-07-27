package com.sirketadi.videocep.download

import kotlin.math.roundToLong

object DownloadProgressEstimator {
    fun fromBytes(
        downloadedBytes: Long,
        totalBytes: Long?,
        speedBytesPerSecond: Long,
    ): Long? {
        if (totalBytes == null || totalBytes <= 0 || speedBytesPerSecond <= 0) return null
        if (downloadedBytes >= totalBytes) return 0
        return ((totalBytes - downloadedBytes + speedBytesPerSecond - 1) / speedBytesPerSecond)
            .coerceAtLeast(1)
    }

    fun fromProgress(progress: Int, elapsedMillis: Long): Long? {
        if (progress >= 100) return 0
        if (progress <= 0 || elapsedMillis <= 0) return null
        return ((elapsedMillis / 1000.0) * (100 - progress) / progress)
            .roundToLong()
            .coerceAtLeast(1)
    }
}
