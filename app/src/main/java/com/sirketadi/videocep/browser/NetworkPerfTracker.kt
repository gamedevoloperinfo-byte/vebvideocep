package com.sirketadi.videocep.browser

import android.os.SystemClock
import com.sirketadi.videocep.BuildConfig
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object NetworkPerfTracker {
    private const val WINDOW_MS = 10000L
    internal val isDebug = BuildConfig.DEBUG

    internal val totalInterceptRequestCount = AtomicInteger(0)
    internal val mainFrameRequestCount = AtomicInteger(0)
    internal val subResourceRequestCount = AtomicInteger(0)
    internal val httpRequestCount = AtomicInteger(0)
    internal val httpsRequestCount = AtomicInteger(0)
    internal val otherSchemeRequestCount = AtomicInteger(0)
    
    internal val adBlockCheckCount = AtomicInteger(0)
    internal val adBlockEnabledRequestCount = AtomicInteger(0)
    internal val adBlockDisabledRequestCount = AtomicInteger(0)
    internal val blockedRequestCount = AtomicInteger(0)
    internal val allowedRequestCount = AtomicInteger(0)
    
    internal val malformedUrlCount = AtomicInteger(0)
    internal val uriParseAttemptCount = AtomicInteger(0)
    internal val uriParseSuccessCount = AtomicInteger(0)
    internal val uriParseFailureCount = AtomicInteger(0)
    
    internal val mediaClassifierCheckCount = AtomicInteger(0)
    internal val mediaCandidateDetectedCount = AtomicInteger(0)
    
    internal val blockedMediaRequestCount = AtomicInteger(0)
    internal val allowedMediaRequestCount = AtomicInteger(0)
    
    internal val interceptDurationMsSum = AtomicLong(0)
    internal val maxInterceptDurationMs = AtomicLong(0)
    
    internal val adBlockDurationMsSum = AtomicLong(0)
    internal val maxAdBlockDurationMs = AtomicLong(0)
    
    internal val uriParseDurationMsSum = AtomicLong(0)
    internal val maxUriParseDurationMs = AtomicLong(0)
    
    internal val mediaClassifierDurationMsSum = AtomicLong(0)
    internal val maxMediaClassifierDurationMs = AtomicLong(0)

    internal val headerFilterDurationMsSum = AtomicLong(0)
    internal val maxHeaderFilterDurationMs = AtomicLong(0)
    
    internal val loggerDurationMsSum = AtomicLong(0)
    internal val maxLoggerDurationMs = AtomicLong(0)

    internal val sameHostRepeatCount = AtomicInteger(0)
    internal val sameUrlRepeatCount = AtomicInteger(0)

    internal val seenHosts = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    internal val seenUrls = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    
    @Volatile
    internal var telemetryWindowStart = System.currentTimeMillis()
    @Volatile
    internal var currentPageUrl = ""
    @Volatile
    internal var currentHost = ""

    fun recordPageChange(url: String) {
        if (!isDebug) return
        currentPageUrl = url
        if (seenUrls.size > 2000) seenUrls.clear()
        if (seenHosts.size > 2000) seenHosts.clear()
    }

    internal inline fun <T> measureIntercept(url: String, isMainFrame: Boolean, scheme: String?, adBlockEnabled: Boolean, block: () -> T): T {
        if (!isDebug) return block()
        
        val startNs = System.nanoTime()
        totalInterceptRequestCount.incrementAndGet()
        if (isMainFrame) mainFrameRequestCount.incrementAndGet() else subResourceRequestCount.incrementAndGet()
        
        when (scheme?.lowercase()) {
            "http" -> httpRequestCount.incrementAndGet()
            "https" -> httpsRequestCount.incrementAndGet()
            else -> otherSchemeRequestCount.incrementAndGet()
        }

        if (adBlockEnabled) adBlockEnabledRequestCount.incrementAndGet()
        else adBlockDisabledRequestCount.incrementAndGet()

        if (!seenUrls.add(url)) sameUrlRepeatCount.incrementAndGet()

        val result = block()
        
        val durationMs = (System.nanoTime() - startNs) / 1_000_000L
        interceptDurationMsSum.addAndGet(durationMs)
        updateMax(maxInterceptDurationMs, durationMs)

        checkAndReport()
        return result
    }

    internal inline fun measureUriParse(block: () -> String): String {
        if (!isDebug) return block()
        uriParseAttemptCount.incrementAndGet()
        val startNs = System.nanoTime()
        val host = try {
            block()
        } catch (e: Exception) {
            uriParseFailureCount.incrementAndGet()
            ""
        }
        val durationMs = (System.nanoTime() - startNs) / 1_000_000L
        uriParseDurationMsSum.addAndGet(durationMs)
        updateMax(maxUriParseDurationMs, durationMs)
        
        if (host.isNotEmpty()) {
            uriParseSuccessCount.incrementAndGet()
            if (!seenHosts.add(host)) sameHostRepeatCount.incrementAndGet()
            currentHost = host
        } else {
            malformedUrlCount.incrementAndGet()
        }
        return host
    }

    internal inline fun measureAdBlock(url: String, block: () -> Boolean): Boolean {
        if (!isDebug) return block()
        adBlockCheckCount.incrementAndGet()
        val startNs = System.nanoTime()
        val blocked = block()
        val durationMs = (System.nanoTime() - startNs) / 1_000_000L
        adBlockDurationMsSum.addAndGet(durationMs)
        updateMax(maxAdBlockDurationMs, durationMs)
        
        if (blocked) {
            blockedRequestCount.incrementAndGet()
            if (MediaClassifier.classify(url) != MediaKind.UNKNOWN) blockedMediaRequestCount.incrementAndGet()
        } else {
            allowedRequestCount.incrementAndGet()
        }
        
        return blocked
    }

    internal inline fun <T> measureMediaClassifier(block: () -> T): T {
        if (!isDebug) return block()
        mediaClassifierCheckCount.incrementAndGet()
        val startNs = System.nanoTime()
        val result = block()
        val durationMs = (System.nanoTime() - startNs) / 1_000_000L
        mediaClassifierDurationMsSum.addAndGet(durationMs)
        updateMax(maxMediaClassifierDurationMs, durationMs)
        return result
    }

    internal inline fun <T> measureHeaderFilter(block: () -> T): T {
        if (!isDebug) return block()
        val startNs = System.nanoTime()
        val result = block()
        val durationMs = (System.nanoTime() - startNs) / 1_000_000L
        headerFilterDurationMsSum.addAndGet(durationMs)
        updateMax(maxHeaderFilterDurationMs, durationMs)
        return result
    }
    
    internal inline fun measureLogger(block: () -> Unit) {
        if (!isDebug) {
            block()
            return
        }
        val startNs = System.nanoTime()
        block()
        val durationMs = (System.nanoTime() - startNs) / 1_000_000L
        loggerDurationMsSum.addAndGet(durationMs)
        updateMax(maxLoggerDurationMs, durationMs)
    }

    fun recordMediaCandidate() {
        if (!isDebug) return
        mediaCandidateDetectedCount.incrementAndGet()
        allowedMediaRequestCount.incrementAndGet()
    }

    fun updateMax(atomic: AtomicLong, value: Long) {
        var current = atomic.get()
        while (value > current && !atomic.compareAndSet(current, value)) {
            current = atomic.get()
        }
    }

    private fun checkAndReport() {
        val now = System.currentTimeMillis()
        val elapsed = now - telemetryWindowStart
        if (elapsed >= WINDOW_MS) {
            synchronized(this) {
                if (System.currentTimeMillis() - telemetryWindowStart >= WINDOW_MS) {
                    report()
                    telemetryWindowStart = System.currentTimeMillis()
                }
            }
        }
    }

    private fun report() {
        val totalReq = totalInterceptRequestCount.get()
        val parseAtmpt = uriParseAttemptCount.get()
        val json = JSONObject().apply {
            put("windowMs", WINDOW_MS)
            put("totalInterceptRequestCount", totalReq)
            put("mainFrameRequestCount", mainFrameRequestCount.get())
            put("subResourceRequestCount", subResourceRequestCount.get())
            put("httpRequestCount", httpRequestCount.get())
            put("httpsRequestCount", httpsRequestCount.get())
            put("otherSchemeRequestCount", otherSchemeRequestCount.get())
            put("adBlockCheckCount", adBlockCheckCount.get())
            put("adBlockEnabledRequestCount", adBlockEnabledRequestCount.get())
            put("adBlockDisabledRequestCount", adBlockDisabledRequestCount.get())
            put("blockedRequestCount", blockedRequestCount.get())
            put("allowedRequestCount", allowedRequestCount.get())
            put("malformedUrlCount", malformedUrlCount.get())
            put("uriParseAttemptCount", parseAtmpt)
            put("uriParseSuccessCount", uriParseSuccessCount.get())
            put("uriParseFailureCount", uriParseFailureCount.get())
            put("mediaClassifierCheckCount", mediaClassifierCheckCount.get())
            put("mediaCandidateDetectedCount", mediaCandidateDetectedCount.get())
            put("uniqueHostCount", seenHosts.size)
            
            put("averageInterceptDurationMs", if (totalReq > 0) interceptDurationMsSum.get().toDouble() / totalReq else 0.0)
            put("maxInterceptDurationMs", maxInterceptDurationMs.get())
            
            val adbCount = adBlockCheckCount.get()
            put("averageAdBlockDurationMs", if (adbCount > 0) adBlockDurationMsSum.get().toDouble() / adbCount else 0.0)
            put("maxAdBlockDurationMs", maxAdBlockDurationMs.get())
            
            put("averageUriParseDurationMs", if (parseAtmpt > 0) uriParseDurationMsSum.get().toDouble() / parseAtmpt else 0.0)
            put("maxUriParseDurationMs", maxUriParseDurationMs.get())
            
            val mcCount = mediaClassifierCheckCount.get()
            put("averageMediaClassifierDurationMs", if (mcCount > 0) mediaClassifierDurationMsSum.get().toDouble() / mcCount else 0.0)
            put("maxMediaClassifierDurationMs", maxMediaClassifierDurationMs.get())
            
            put("averageHeaderFilterDurationMs", if (totalReq > 0) headerFilterDurationMsSum.get().toDouble() / totalReq else 0.0)
            put("maxHeaderFilterDurationMs", maxHeaderFilterDurationMs.get())
            
            put("averageLoggerDurationMs", if (totalReq > 0) loggerDurationMsSum.get().toDouble() / totalReq else 0.0)
            put("maxLoggerDurationMs", maxLoggerDurationMs.get())
            
            put("sameHostRepeatRate", if (parseAtmpt > 0) sameHostRepeatCount.get().toDouble() / parseAtmpt else 0.0)
            put("sameUrlRepeatRate", if (totalReq > 0) sameUrlRepeatCount.get().toDouble() / totalReq else 0.0)
            
            put("blockedMediaRequestCount", blockedMediaRequestCount.get())
            put("allowedMediaRequestCount", allowedMediaRequestCount.get())
            
            put("totalMeasuredCpuTimeMs", interceptDurationMsSum.get())
            put("currentPageUrl", currentPageUrl)
            put("currentHost", currentHost)
        }
        
        DebugLogger.logEvent("NETWORK_PERF_SUMMARY", json.toString())
    }
}
