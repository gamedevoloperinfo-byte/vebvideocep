package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserFailureMapperTest {
    @Test
    fun `host lookup becomes dns failure`() {
        assertEquals(
            BrowserFailure.DnsFailure,
            BrowserFailureMapper.fromWebViewError(-2, "host lookup"),
        )
    }

    @Test
    fun `timeout becomes timeout failure`() {
        assertEquals(
            BrowserFailure.Timeout,
            BrowserFailureMapper.fromWebViewError(-8, "timeout"),
        )
    }

    @Test
    fun `redirect loop becomes too many redirects`() {
        assertEquals(
            BrowserFailure.TooManyRedirects,
            BrowserFailureMapper.fromWebViewError(-9, "redirect"),
        )
    }

    @Test
    fun `unknown error preserves safe description`() {
        val result = BrowserFailureMapper.fromWebViewError(-99, "unknown")
        assertTrue(result is BrowserFailure.Unknown)
        assertEquals("unknown", (result as BrowserFailure.Unknown).description)
    }
}
