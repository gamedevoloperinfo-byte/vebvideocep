package com.sirketadi.videocep.browser

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class BrowserSessionManagerTest {

    private lateinit var manager: BrowserSessionManager

    @Before
    fun setup() {
        manager = BrowserSessionManager()
    }

    @Test
    fun initialSessionCreated() {
        assertEquals(1, manager.sessions.size)
        assertNotNull(manager.activeSession)
        assertEquals(manager.sessions.first().sessionId, manager.activeSessionId)
    }

    @Test
    fun createSessionAddsSession() {
        val initialSize = manager.sessions.size
        val newSession = manager.createSession("https://example.com")
        
        assertNotNull(newSession)
        assertEquals(initialSize + 1, manager.sessions.size)
        assertEquals("https://example.com", newSession?.pageUrl)
        assertEquals("https://example.com", newSession?.lastUserRequestedUrl)
        assertEquals(newSession?.sessionId, manager.activeSessionId)
    }

    @Test
    fun selectSessionChangesActiveSession() {
        val session1 = manager.activeSession
        val session2 = manager.createSession()
        
        assertEquals(session2?.sessionId, manager.activeSessionId)
        
        manager.selectSession(session1!!.sessionId)
        assertEquals(session1.sessionId, manager.activeSessionId)
        assertTrue(session1.isActive)
        assertFalse(session2!!.isActive)
    }

    @Test
    fun closeInactiveSessionRemovesOnlyThatSession() {
        val session1 = manager.activeSession
        val session2 = manager.createSession()
        
        manager.closeSession(session1!!.sessionId)
        
        assertFalse(manager.sessions.contains(session1))
        assertTrue(manager.sessions.contains(session2))
        assertEquals(session2?.sessionId, manager.activeSessionId)
    }

    @Test
    fun closeActiveSessionSelectsValidSession() {
        val session1 = manager.activeSession
        val session2 = manager.createSession()
        
        manager.closeSession(session2!!.sessionId)
        
        assertFalse(manager.sessions.contains(session2))
        assertEquals(session1?.sessionId, manager.activeSessionId)
    }

    @Test
    fun closeLastSessionCreatesNewBlankSession() {
        val session1 = manager.activeSession
        manager.closeSession(session1!!.sessionId)
        
        assertEquals(1, manager.sessions.size)
        assertNotEquals(session1.sessionId, manager.activeSessionId)
        assertEquals(manager.sessions.first().sessionId, manager.activeSessionId)
    }

    @Test
    fun maxSessionLimitIsEnforced() {
        for (i in 0..10) {
            manager.createSession()
        }
        assertEquals(10, manager.sessions.size)
        
        val overLimitSession = manager.createSession()
        assertNull(overLimitSession)
        assertEquals(10, manager.sessions.size)
    }

    @Test
    fun sessionStateIsIsolated() {
        val session1 = manager.activeSession
        val session2 = manager.createSession()
        
        session1?.pageUrl = "url1"
        session2?.pageUrl = "url2"
        
        assertEquals("url1", session1?.pageUrl)
        assertEquals("url2", session2?.pageUrl)
    }

    @Test
    fun candidateStateIsIsolated() = kotlinx.coroutines.runBlocking {
        val session1 = manager.activeSession
        val session2 = manager.createSession()
        
        val candidate = MediaCandidate(url = "https://example.com/video.mp4", pageUrl = "https://example.com", kind = MediaKind.DIRECT)
        session1?.candidateStore?.recordCandidate(candidate, 0) // session generation is 0
        
        kotlinx.coroutines.delay(100)
        
        assertEquals(1, session1?.candidateStore?.candidatesFlow?.value?.size)
        assertEquals(0, session2?.candidateStore?.candidatesFlow?.value?.size)
    }

    @Test
    fun destroyAllClearsSessions() {
        manager.createSession()
        manager.createSession()
        
        manager.destroyAll()
        
        assertEquals(0, manager.sessions.size)
        assertNull(manager.activeSessionId)
    }

    @Test
    fun switchingSessionRebindsFabCandidateSource() = kotlinx.coroutines.runBlocking {
        val session1 = manager.activeSession
        val session2 = manager.createSession()
        
        manager.selectSession(session1!!.sessionId)
        assertEquals(session1.sessionId, manager.activeSessionId)
        
        val candidate = MediaCandidate(url = "https://example.com/video.mp4", pageUrl = "https://example.com", kind = MediaKind.DIRECT)
        session1.candidateStore.recordCandidate(candidate, 0)
        kotlinx.coroutines.delay(100)
        
        assertEquals(1, manager.activeSession?.candidateStore?.candidatesFlow?.value?.size)
        
        manager.selectSession(session2!!.sessionId)
        assertEquals(0, manager.activeSession?.candidateStore?.candidatesFlow?.value?.size)
        
        manager.selectSession(session1.sessionId)
        assertEquals(1, manager.activeSession?.candidateStore?.candidatesFlow?.value?.size)
    }

    @Test
    fun closingActiveSessionBindsFabToNewActiveSession() = kotlinx.coroutines.runBlocking {
        val session1 = manager.activeSession
        val session2 = manager.createSession()
        
        val candidate = MediaCandidate(url = "https://example.com/video.mp4", pageUrl = "https://example.com", kind = MediaKind.DIRECT)
        session2?.candidateStore?.recordCandidate(candidate, 0)
        kotlinx.coroutines.delay(100)
        
        manager.selectSession(session2!!.sessionId)
        assertEquals(1, manager.activeSession?.candidateStore?.candidatesFlow?.value?.size)
        
        manager.closeSession(session2.sessionId)
        assertEquals(session1?.sessionId, manager.activeSessionId)
        assertEquals(0, manager.activeSession?.candidateStore?.candidatesFlow?.value?.size)
    }
}
