#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT
cd "$ROOT"

node scripts/verify_instagram_26_contract.mjs

if ! command -v kotlinc >/dev/null 2>&1; then
  echo "INSTAGRAM_26_PURE_KOTLIN_SKIPPED kotlinc_not_found"
  exit 0
fi

cat > "$TMP_DIR/Instagram26CoreCheck.kt" <<'KOTLIN'
package com.sirketadi.videocep.browser.instagram

import com.sirketadi.videocep.browser.MediaKind
import com.sirketadi.videocep.browser.SiteRequestContextStore
import okhttp3.OkHttpClient

private var passed = 0
private fun checkContract(name: String, condition: Boolean) {
    check(condition) { "FAILED: $name" }
    passed++
}

fun main() {
    val normalizer = InstagramUrlNormalizer(OkHttpClient())
    val reel = normalizer.normalizeWithoutNetwork(
        "Bak https://m.instagram.com/reels/AbC_123/?igsh=secret&utm_source=x",
    )
    checkContract("reel canonicalized", reel?.canonicalUrl == "https://www.instagram.com/reel/AbC_123/")
    checkContract("profile rejected", normalizer.normalizeWithoutNetwork("https://instagram.com/example/") == null)
    checkContract("lookalike rejected", normalizer.normalizeWithoutNetwork("https://instagram.com.example/reel/ABC/") == null)
    checkContract("nonstandard port rejected", normalizer.normalizeWithoutNetwork("https://www.instagram.com:8443/reel/ABC/") == null)

    val recipe = InstagramResolutionRecipe(
        canonicalPostUrl = "https://www.instagram.com/reel/ABC/",
        mediaId = "1",
        mediaIndex = 0,
        selectedQualityKey = "720|direct",
        resolverMode = InstagramResolverMode.PUBLIC,
        createdAt = 1L,
    )
    checkContract("recipe identity ignores timestamp", recipe.sameDownloadIdentity(recipe.copy(createdAt = 2L)))
    checkContract("recipe identity separates carousel items", !recipe.sameDownloadIdentity(recipe.copy(mediaIndex = 1)))
    checkContract("recipe identity separates quality", !recipe.sameDownloadIdentity(recipe.copy(selectedQualityKey = "1080|direct")))

    checkContract("Instagram page host accepted", InstagramRequestContext.isInstagramPageHost("https://www.instagram.com/reel/A/"))
    checkContract("Instagram media host accepted", InstagramRequestContext.isInstagramMediaHost("https://scontent.cdninstagram.com/a.mp4"))
    checkContract("external media host rejected", !InstagramRequestContext.isInstagramMediaHost("https://evil.example/a.mp4"))

    val authenticatedContext = InstagramRequestContext(
        userAgent = "ua",
        cookies = "sessionid=private; csrftoken=secret",
        csrfToken = "secret",
        appId = "app",
        asbdId = "asbd",
        referer = "https://www.instagram.com/reel/A/",
        authenticated = true,
        capturedAt = 1L,
    )
    checkContract(
        "Instagram page cookie not leaked to inline DASH segments",
        authenticatedContext.headersForManifestSegments().keys.none { it.equals("Cookie", true) },
    )
    checkContract(
        "target CDN cookie stays target-bound",
        authenticatedContext.headersForMedia(
            "https://scontent.cdninstagram.com/a.mp4",
            "cdn=one",
        )["Cookie"] == "cdn=one",
    )

    val contextStore = SiteRequestContextStore()
    contextStore.observe(
        pageUrl = "https://www.instagram.com/reel/A/",
        requestUrl = "https://www.instagram.com/api/graphql",
        headers = mapOf("X-IG-App-ID" to "ig-app"),
    )
    checkContract(
        "Instagram header does not cross to Facebook",
        contextStore.snapshot("https://www.facebook.com/watch").isEmpty(),
    )
    checkContract(
        "Instagram auth headers are not injected into CDN requests",
        contextStore.enrich(
            pageUrl = "https://www.instagram.com/reel/A/",
            mediaUrl = "https://scontent.cdninstagram.com/a.mp4",
            captured = mapOf("Referer" to "https://www.instagram.com/reel/A/"),
        ).keys.none { it.equals("X-IG-App-ID", true) },
    )
    checkContract(
        "Instagram auth headers remain available to first-party API requests",
        contextStore.enrich(
            pageUrl = "https://www.instagram.com/reel/A/",
            mediaUrl = "https://www.instagram.com/api/graphql",
            captured = emptyMap(),
        )["X-IG-App-ID"] == "ig-app",
    )

    val safeManifest = """
        <MPD xmlns="urn:mpeg:dash:schema:mpd:2011"><Period>
        <AdaptationSet mimeType="video/mp4"><Representation id="v" height="720" bandwidth="1000">
        <BaseURL>https://scontent.cdninstagram.com/video.mp4</BaseURL>
        </Representation></AdaptationSet></Period></MPD>
    """.trimIndent()
    val unsafeManifest = safeManifest.replace("scontent.cdninstagram.com", "evil.example")
    fun media(manifest: String) = InstagramMediaResult(
        canonicalUrl = "https://www.instagram.com/reel/ABC/",
        mediaId = "1",
        title = "Test",
        resolverMode = InstagramResolverMode.PUBLIC,
        items = listOf(
            InstagramMediaItem(
                mediaIndex = 0,
                mediaId = "1",
                title = "Test",
                thumbnailUrl = null,
                durationMs = null,
                variants = listOf(
                    InstagramMediaVariant(
                        url = null,
                        inlineDashManifest = manifest,
                        kind = MediaKind.DASH,
                        headers = mapOf("Referer" to "https://www.instagram.com/"),
                        label = "DASH",
                        mediaIndex = 0,
                        qualityKey = "dash:720",
                    ),
                ),
            ),
        ),
    )
    checkContract("safe inline DASH adapted", InstagramMediaAdapter().adapt(media(safeManifest)).variants.isNotEmpty())
    checkContract("external inline DASH rejected", InstagramMediaAdapter().adapt(media(unsafeManifest)).variants.isEmpty())

    println("INSTAGRAM_26_CORE_TESTS_PASS count=$passed")
}
KOTLIN

kotlinc \
  verification/compile_stubs/org/json/Json.kt \
  verification/compile_stubs/okhttp3/OkHttp.kt \
  app/src/main/java/com/sirketadi/videocep/browser/MediaModels.kt \
  app/src/main/java/com/sirketadi/videocep/browser/DashManifestParser.kt \
  app/src/main/java/com/sirketadi/videocep/browser/SiteRequestContextStore.kt \
  app/src/main/java/com/sirketadi/videocep/browser/instagram/InstagramUrlNormalizer.kt \
  app/src/main/java/com/sirketadi/videocep/browser/instagram/InstagramResolutionRecipe.kt \
  app/src/main/java/com/sirketadi/videocep/browser/instagram/InstagramSessionProvider.kt \
  app/src/main/java/com/sirketadi/videocep/browser/instagram/InstagramMediaResult.kt \
  app/src/main/java/com/sirketadi/videocep/browser/instagram/InstagramMediaVariant.kt \
  app/src/main/java/com/sirketadi/videocep/browser/instagram/InstagramMediaAdapter.kt \
  verification/compile_stubs/android/content/Context.kt \
  verification/compile_stubs/android/webkit/CookieManager.kt \
  verification/compile_stubs/android/webkit/WebSettings.kt \
  -cp /root/.sdkman/candidates/kotlin/1.9.0/lib/kotlinx-coroutines-core-jvm.jar \
  "$TMP_DIR/Instagram26CoreCheck.kt" \
  -include-runtime \
  -d "$TMP_DIR/instagram26-core.jar"

java -cp "$TMP_DIR/instagram26-core.jar:/root/.sdkman/candidates/kotlin/1.9.0/lib/kotlinx-coroutines-core-jvm.jar" \
  com.sirketadi.videocep.browser.instagram.Instagram26CoreCheckKt
