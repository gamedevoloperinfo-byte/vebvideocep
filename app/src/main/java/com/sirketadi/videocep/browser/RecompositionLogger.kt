package com.sirketadi.videocep.browser

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import java.util.concurrent.ConcurrentHashMap

object RecompositionLogger {
    private var lastLogTime = System.currentTimeMillis()
    private val counts = ConcurrentHashMap<String, Int>()

    fun log(tag: String) {
        val currentCount = counts.getOrDefault(tag, 0) + 1
        counts[tag] = currentCount
        
        val now = System.currentTimeMillis()
        if (now - lastLogTime >= 5000L) { // 5-second window
            val elapsed = now - lastLogTime
            lastLogTime = now
            val summary = counts.map { "${it.key}: ${it.value}" }.joinToString(" | ")
            if (summary.isNotEmpty()) {
                DebugLogger.log("BROWSER_PERF_SUMMARY", "elapsed: ${elapsed}ms | $summary")
                counts.clear()
            }
        }
    }
}

@Composable
inline fun RecompositionTracker(tag: String) {
    SideEffect {
        RecompositionLogger.log(tag)
    }
}
