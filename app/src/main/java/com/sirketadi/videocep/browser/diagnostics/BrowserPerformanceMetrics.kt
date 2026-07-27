package com.sirketadi.videocep.browser.diagnostics

/**
 * Tracks browser performance metrics such as page load time (Time To Render - TTR).
 */
class BrowserPerformanceMetrics {
    private var pageLoadStartTime: Long = 0
    private var ttrMs: Long = -1

    fun onPageLoadStarted() {
        pageLoadStartTime = System.currentTimeMillis()
    }

    fun onPageLoadCompleted() {
        if (pageLoadStartTime > 0) {
            ttrMs = System.currentTimeMillis() - pageLoadStartTime
        }
    }

    fun getTtr(): Long {
        return ttrMs
    }
    
    fun reset() {
        pageLoadStartTime = 0
        ttrMs = -1
    }
}
