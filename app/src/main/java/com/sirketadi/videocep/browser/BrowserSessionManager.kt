package com.sirketadi.videocep.browser

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

class BrowserSessionManager(
    private val onSessionClosed: (String) -> Unit = {},
) {
    private val MAX_SESSIONS = 10
    
    val sessions = mutableStateListOf<BrowserSession>()
    
    var activeSessionId by mutableStateOf<String?>(null)
        private set
    
    val activeSession: BrowserSession?
        get() = sessions.find { it.sessionId == activeSessionId }

    init {
        createSession()
    }

    fun createSession(url: String = ""): BrowserSession? {
        if (sessions.size >= MAX_SESSIONS) {
            DebugLogger.log("SESSION_LIMIT_REACHED", "max: $MAX_SESSIONS")
            return null
        }
        val session = BrowserSession().apply {
            if (url.isNotBlank()) {
                pageUrl = url
                address = url
                lastUserRequestedUrl = url
            }
        }
        sessions.add(session)
        selectSession(session.sessionId)
        DebugLogger.log("SESSION_CREATED", "id: ${session.sessionId} | total: ${sessions.size}")
        return session
    }

    fun selectSession(sessionId: String) {
        val oldSession = activeSession
        val newSession = sessions.find { it.sessionId == sessionId }
        if (newSession != null && oldSession?.sessionId != sessionId) {
            DebugLogger.log("SESSION_SWITCH_STARTED", "from: ${oldSession?.sessionId} to: $sessionId")
            val startMs = System.currentTimeMillis()
            
            oldSession?.isActive = false
            oldSession?.let { ServiceWorkerMediaCapture.updateIsActive(it.sessionId, false) }
            oldSession?.webViewInstance?.evaluateJavascript(
                "window.__videoCepSetCapturePaused && window.__videoCepSetCapturePaused(true);",
                null,
            )
            oldSession?.webViewInstance?.onPause()
            
            newSession.isActive = true
            ServiceWorkerMediaCapture.updateIsActive(newSession.sessionId, true)
            newSession.lastUsedTime = System.currentTimeMillis()
            activeSessionId = sessionId
            newSession.webViewInstance?.onResume()
            newSession.webViewInstance?.evaluateJavascript(
                "window.__videoCepSetCapturePaused && window.__videoCepSetCapturePaused(false);",
                null,
            )
            
            val elapsedMs = System.currentTimeMillis() - startMs
            DebugLogger.log("SESSION_SELECTED", "id: $sessionId")
            DebugLogger.log("SESSION_SWITCH_COMPLETED", "elapsedMs: $elapsedMs")
        }
    }

    fun closeSession(sessionId: String) {
        val session = sessions.find { it.sessionId == sessionId } ?: return
        
        DebugLogger.log("SESSION_CLOSE_REQUESTED", "id: $sessionId")
        DebugLogger.log("SESSION_DESTROY_STARTED", "id: $sessionId")
        
        session.recoveryState = RendererRecoveryState.CLOSED
        DebugLogger.log("WEBVIEW_INSTANCE_DESTROY_REQUESTED", "instanceId: $sessionId")
        // BrowserSession.release() is the single owner of WebView and registry
        // cleanup. Destroying the WebView here first used to bypass bridge/client
        // cleanup because release() then observed a null instance.
        session.release()
        DebugLogger.log("WEBVIEW_INSTANCE_DESTROYED", "instanceId: $sessionId")
        
        sessions.remove(session)
        onSessionClosed(sessionId)
        DebugLogger.log("SESSION_CLOSED", "id: $sessionId")
        DebugLogger.log("SESSION_DESTROYED", "id: $sessionId")
        
        if (sessions.isEmpty()) {
            activeSessionId = null
            DebugLogger.log("SESSION_LAST_TAB_RECREATED", "")
            createSession()
        } else if (activeSessionId == sessionId) {
            val nextSession = sessions.maxByOrNull { it.lastUsedTime }
            if (nextSession != null) {
                selectSession(nextSession.sessionId)
            }
        }
        DebugLogger.log("SESSION_COUNT_CHANGED", "total: ${sessions.size}")
    }

    fun destroyAll() {
        sessions.toList().forEach { session ->
            session.recoveryState = RendererRecoveryState.CLOSED
            DebugLogger.log(
                "WEBVIEW_INSTANCE_DESTROY_REQUESTED",
                "instanceId: ${session.sessionId}",
            )
            session.release()
            onSessionClosed(session.sessionId)
            DebugLogger.log(
                "WEBVIEW_INSTANCE_DESTROYED",
                "instanceId: ${session.sessionId}",
            )
        }
        sessions.clear()
        activeSessionId = null
    }
}
