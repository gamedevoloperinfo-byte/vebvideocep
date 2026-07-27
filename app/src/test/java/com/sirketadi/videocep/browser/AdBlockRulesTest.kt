package com.sirketadi.videocep.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockRulesTest {
    @Test
    fun `blocks known ad hosts without blocking media hosts`() {
        assertTrue(AdBlockRules.isBlockedHost("wargamings.net"))
        assertTrue(AdBlockRules.isBlockedHost("cdn.wargamings.net"))
        assertFalse(AdBlockRules.isBlockedHost("downloader.disk.yandex.ru"))
        assertFalse(AdBlockRules.isBlockedHost("www.ddizi.im"))
    }
}

class AdBlockPlaybackFailOpenTest {
    @org.junit.Test
    fun `critical player and manifest resources are fail open on non ad hosts`() {
        org.junit.Assert.assertFalse(
            AdBlockRules.shouldBlock("https://cdn.example.com/player/master.m3u8?token=abc")
        )
        org.junit.Assert.assertFalse(
            AdBlockRules.shouldBlock("https://api.example.com/graphql?operation=Playback")
        )
    }

    @org.junit.Test
    fun `known ad host remains blocked even when path looks like media`() {
        org.junit.Assert.assertTrue(
            AdBlockRules.shouldBlock("https://video.doubleclick.net/player/master.m3u8")
        )
    }
}
