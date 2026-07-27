package com.sirketadi.videocep.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCandidateFilterTest {
    @Test
    fun `rejects ambient vimeo portrait and custom assets from passive response`() {
        assertFalse(
            MediaCandidateFilter.shouldAcceptPassiveResponse(
                "https://i.vimeocdn.com/portrait/123_72x72",
                "https://vimeo.com/watch",
            ),
        )
        assertFalse(
            MediaCandidateFilter.shouldAcceptPassiveResponse(
                "https://i.vimeocdn.com/custom_asset/abc",
                "https://vimeo.com/watch",
            ),
        )
    }

    @Test
    fun `same url in different playback sessions stays isolated`() {
        val first = MediaCandidate(
            url = "https://cdn.example/video.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            playbackSessionId = "first",
        )
        val second = first.copy(playbackSessionId = "second")

        assertFalse(MediaCandidateFilter.isSameVariant(first, second))
    }

    @Test
    fun rejectsStreamingSegmentsAndAdCandidates() {
        assertFalse(MediaCandidateFilter.shouldAccept("https://cdn.example/video/segment-12.ts", MediaKind.UNKNOWN))
        assertFalse(MediaCandidateFilter.shouldAccept("https://cdn.example/video/init.mp4", MediaKind.DIRECT))
        assertFalse(
            MediaCandidateFilter.shouldAccept(
                "https://video.twimg.com/amplify_video/42/vid/avc1/0/0/init-file.mp4",
                MediaKind.DIRECT,
            ),
        )
        assertFalse(MediaCandidateFilter.shouldAccept("https://cdn.example/vast/preroll.mp4", MediaKind.DIRECT))
        assertFalse(MediaCandidateFilter.shouldAccept("https://video.doubleclick.net/movie.mp4", MediaKind.DIRECT))
        assertFalse(MediaCandidateFilter.shouldAccept("https://site.example/manifest.webmanifest", MediaKind.UNKNOWN))
        assertFalse(MediaCandidateFilter.shouldAccept("https://site.example/uploads/malker/promo.mp4", MediaKind.DIRECT))
    }

    @Test
    fun acceptsManifestAndDirectMediaCandidates() {
        assertTrue(MediaCandidateFilter.shouldAccept("https://cdn.example/master.m3u8?token=secret", MediaKind.HLS))
        assertTrue(MediaCandidateFilter.shouldAccept("https://cdn.example/content?id=42", MediaKind.UNKNOWN))
    }

    @Test
    fun deduplicatesRotatingTokensButPreservesQuality() {
        val first = MediaCandidateFilter.identityKey(
            "https://cdn.example/video.mp4?token=one&quality=720&expires=1",
        )
        val second = MediaCandidateFilter.identityKey(
            "https://cdn.example/video.mp4?token=two&quality=720&expires=2",
        )
        val otherQuality = MediaCandidateFilter.identityKey(
            "https://cdn.example/video.mp4?token=two&quality=1080&expires=2",
        )

        assertEquals(first, second)
        assertFalse(first == otherQuality)
    }

    @Test
    fun transportStreamIsNotClassifiedAsStandaloneMedia() {
        assertEquals(MediaKind.UNKNOWN, MediaClassifier.classify("https://cdn.example/segment.ts"))
    }

    @Test
    fun keepsDifferentMeasuredQualitiesForTheSameSignedPath() {
        val first = MediaCandidate(
            url = "https://cdn.example/video.mp4?token=one",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = 1280,
            height = 720,
        )
        val sameQuality = first.copy(url = "https://cdn.example/video.mp4?token=two")
        val otherQuality = sameQuality.copy(width = 1920, height = 1080)
        val headersOnly = sameQuality.copy(width = null, height = null)

        assertTrue(MediaCandidateFilter.isSameVariant(first, sameQuality))
        assertFalse(MediaCandidateFilter.isSameVariant(first, otherQuality))
        assertTrue(MediaCandidateFilter.isSameVariant(first, headersOnly))
    }

    @Test
    fun explicitHlsQualitiesReplaceAutomaticDuplicates() {
        val automatic = MediaVariant(
            url = "https://cdn.example/master.m3u8",
            title = "Orijinal",
            kind = MediaKind.HLS,
            headers = emptyMap(),
        )
        val quality = automatic.copy(
            url = "data:application/x-mpegURL;base64,quality",
            title = "1080p",
            height = 1080,
            bandwidth = 4_000_000,
        )
        val direct = automatic.copy(
            url = "https://cdn.example/movie.mp4",
            title = "Orijinal",
            kind = MediaKind.DIRECT,
        )

        assertEquals(
            listOf(quality, direct),
            preferExplicitQualities(listOf(automatic, quality, direct)),
        )
    }

    // --- Universal resolution filtering tests ---

    @Test
    fun rejectsTinyCandidateWithBothDimensionsKnown() {
        val tiny = MediaCandidate(
            url = "https://cdn.example/ad.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = 160,
            height = 90,
        )
        assertFalse(MediaCandidateFilter.hasViableResolution(tiny))
    }

    @Test
    fun rejectsWideCandidateWhenItsKnownHeightIs90p() {
        val banner = MediaCandidate(
            url = "https://cdn.example/wide-banner.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = 640,
            height = 90,
        )

        assertFalse(MediaCandidateFilter.hasViableResolution(banner))
    }

    @Test
    fun rejectsCandidateWithBothDimensionsBelowThreshold() {
        val small = MediaCandidate(
            url = "https://cdn.example/tracker.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = 100,
            height = 100,
        )
        assertFalse(MediaCandidateFilter.hasViableResolution(small))
    }

    @Test
    fun acceptsCandidateWithUnknownDimensions() {
        val unknown = MediaCandidate(
            url = "https://cdn.example/stream.m3u8",
            pageUrl = "https://example.com",
            kind = MediaKind.HLS,
            width = null,
            height = null,
        )
        assertTrue(MediaCandidateFilter.hasViableResolution(unknown))
    }

    @Test
    fun rejectsCandidateWithOnlyHeightKnownIfBelowThreshold() {
        val heightOnly = MediaCandidate(
            url = "https://cdn.example/video.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = null,
            height = 90,
        )
        // Width unknown, but height is known and tiny → reject
        assertFalse(MediaCandidateFilter.hasViableResolution(heightOnly))
    }

    @Test
    fun acceptsCandidateWithOnlyHeightKnownIfAboveThreshold() {
        val heightOnly = MediaCandidate(
            url = "https://cdn.example/video.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = null,
            height = 240,
        )
        assertTrue(MediaCandidateFilter.hasViableResolution(heightOnly))
    }

    @Test
    fun rejectsCandidateWithOnlyWidthKnownIfBelowThreshold() {
        val widthOnly = MediaCandidate(
            url = "https://cdn.example/video.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = 90,
            height = null,
        )
        // Height unknown, but width is known and tiny → reject
        assertFalse(MediaCandidateFilter.hasViableResolution(widthOnly))
    }

    @Test
    fun acceptsCandidateWithOnlyWidthKnownIfAboveThreshold() {
        val widthOnly = MediaCandidate(
            url = "https://cdn.example/video.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = 320,
            height = null,
        )
        assertTrue(MediaCandidateFilter.hasViableResolution(widthOnly))
    }

    @Test
    fun rejectsWideCandidateWhenKnownHeightIsBelowThreshold() {
        val wideButShort = MediaCandidate(
            url = "https://cdn.example/banner.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = 320,
            height = 50,
        )
        // Known height wins; width must not allow a short banner to pass.
        assertFalse(MediaCandidateFilter.hasViableResolution(wideButShort))
    }

    @Test
    fun acceptsNormalResolutionCandidate() {
        val normal = MediaCandidate(
            url = "https://cdn.example/movie.mp4",
            pageUrl = "https://example.com",
            kind = MediaKind.DIRECT,
            width = 1280,
            height = 720,
        )
        assertTrue(MediaCandidateFilter.hasViableResolution(normal))
    }

    @Test
    fun isViableVariantRejectsHeight90() {
        assertFalse(MediaCandidateFilter.isViableVariant(90))
    }

    @Test
    fun isViableVariantRejectsHeight100() {
        assertFalse(MediaCandidateFilter.isViableVariant(100))
    }

    @Test
    fun isViableVariantAcceptsNullHeight() {
        assertTrue(MediaCandidateFilter.isViableVariant(null))
    }

    @Test
    fun isViableVariantAccepts144p() {
        assertTrue(MediaCandidateFilter.isViableVariant(144))
    }

    @Test
    fun isViableVariantAccepts240p() {
        assertTrue(MediaCandidateFilter.isViableVariant(240))
    }

    @Test
    fun isViableVariantAccepts720p() {
        assertTrue(MediaCandidateFilter.isViableVariant(720))
    }

    @Test
    fun isViableVariantAccepts1080p() {
        assertTrue(MediaCandidateFilter.isViableVariant(1080))
    }
}
