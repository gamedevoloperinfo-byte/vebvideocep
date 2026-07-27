package com.sirketadi.videocep.browser.instagram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramResolutionRecipeTest {
    @Test
    fun `recipe round trip stores no cookie token or signed media url`() {
        val recipe = InstagramResolutionRecipe(
            canonicalPostUrl = "https://www.instagram.com/reel/ABC/",
            mediaId = "123",
            mediaIndex = 2,
            selectedQualityKey = "1080|video",
            resolverMode = InstagramResolverMode.AUTHENTICATED,
            createdAt = 99L,
        )

        val json = recipe.toJson()
        val restored = InstagramResolutionRecipe.fromJson(json)

        assertEquals(recipe, restored)
        assertFalse(json.contains("sessionid", ignoreCase = true))
        assertFalse(json.contains("csrftoken", ignoreCase = true))
        assertFalse(json.contains("cdninstagram", ignoreCase = true))
    }

    @Test
    fun `unsafe and non Instagram recipes are rejected`() {
        assertNull(
            InstagramResolutionRecipe.fromJson(
                """{"canonicalPostUrl":"file:///etc/passwd","mediaIndex":0}""",
            ),
        )
        assertNull(
            InstagramResolutionRecipe.fromJson(
                """{"canonicalPostUrl":"https://evil.example/reel/ABC/","mediaIndex":0}""",
            ),
        )
        assertNull(
            InstagramResolutionRecipe.fromJson(
                """{"canonicalPostUrl":"https://instagram.com.example/reel/ABC/","mediaIndex":0}""",
            ),
        )
    }

    @Test
    fun `download identity includes canonical url media index and quality`() {
        val base = InstagramResolutionRecipe(
            canonicalPostUrl = "https://www.instagram.com/p/ABC/",
            mediaId = "1",
            mediaIndex = 0,
            selectedQualityKey = "720|direct",
            resolverMode = InstagramResolverMode.PUBLIC,
            createdAt = 1L,
        )
        assertEquals(true, base.sameDownloadIdentity(base.copy(createdAt = 2L, mediaId = "changed")))
        assertEquals(false, base.sameDownloadIdentity(base.copy(mediaIndex = 1)))
        assertEquals(false, base.sameDownloadIdentity(base.copy(selectedQualityKey = "1080|direct")))
    }
}
