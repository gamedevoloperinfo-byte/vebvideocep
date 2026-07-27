package com.sirketadi.videocep.browser.diagnostics

/**
 * Interface to collect diagnostic events and metrics for the browser component.
 * Prepares to replace static DebugLogger usages with structured Event and Error data.
 */
interface BrowserDiagnosticsCollector {
    fun recordEvent(event: BrowserEvent)
    fun recordError(error: BrowserError)
}

sealed class BrowserEvent {
    object PageLoadStarted : BrowserEvent()
    data class PageLoadCompleted(val url: String) : BrowserEvent()
    object MediaCaptureSuccess : BrowserEvent()
}

sealed class BrowserError {
    data class RendererCrash(val details: String) : BrowserError()
    data class PageLoadFailed(val url: String, val errorCode: Int) : BrowserError()
    data class MediaCaptureFailed(val reason: String) : BrowserError()
}
