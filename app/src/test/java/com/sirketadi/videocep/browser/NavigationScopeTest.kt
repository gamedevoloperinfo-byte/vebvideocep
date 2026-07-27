package com.sirketadi.videocep.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationScopeTest {
    @Test
    fun `keeps candidates for query-only navigation on the same page`() {
        assertFalse(
            NavigationScope.shouldReset(
                "https://www.example.com/watch?id=one",
                "https://www.example.com/watch?id=two",
            ),
        )
    }

    @Test
    fun `resets candidates when page path changes on the same host`() {
        assertTrue(
            NavigationScope.shouldReset(
                "https://www.example.com/watch/one",
                "https://www.example.com/watch/two",
            ),
        )
    }

    @Test
    fun `normalizes default ports and trailing slash`() {
        assertFalse(
            NavigationScope.shouldReset(
                "https://example.com:443/watch/",
                "https://example.com/watch",
            ),
        )
    }

    @Test
    fun `resets candidates for origin or malformed navigation`() {
        assertTrue(
            NavigationScope.shouldReset(
                "https://example.com/watch",
                "https://cdn.example.com/watch",
            ),
        )
        assertTrue(NavigationScope.shouldReset("", "https://example.com/watch"))
        assertTrue(NavigationScope.shouldReset("https://example.com/watch", "not a url"))
    }
}
