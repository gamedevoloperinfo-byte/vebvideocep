package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserViewModelIntentTest {
    @Test
    fun `subsequent external url updates the retained active session`() {
        val viewModel = BrowserViewModel()
        viewModel.init(null)

        viewModel.init("https://example.com/shared")

        val session = checkNotNull(viewModel.sessionManager.activeSession)
        assertEquals("https://example.com/shared", session.pageUrl)
        assertEquals("https://example.com/shared", session.address)
        assertEquals("https://example.com/shared", session.lastUserRequestedUrl)
        assertEquals(NavigationOrigin.USER, session.currentNavigationOrigin)
    }
}
