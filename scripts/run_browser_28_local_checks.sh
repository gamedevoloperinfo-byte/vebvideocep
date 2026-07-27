#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

cd "$ROOT"

node --check app/src/main/assets/media_capture.js
node scripts/verify_media_capture_contract.mjs
node scripts/verify_browser_28_contract.mjs
node scripts/verify_instagram_26_contract.mjs

if ! command -v kotlinc >/dev/null 2>&1; then
  echo "BROWSER_28_PURE_KOTLIN_SKIPPED kotlinc_not_found"
  exit 0
fi

mkdir -p "$TMP_DIR/android/webkit" "$TMP_DIR/com/sirketadi/videocep/browser"
cat > "$TMP_DIR/android/webkit/WebSettings.kt" <<'KOTLIN'
package android.webkit
object WebSettings {
    const val MIXED_CONTENT_NEVER_ALLOW: Int = 1
    const val MIXED_CONTENT_COMPATIBILITY_MODE: Int = 2
    const val MIXED_CONTENT_ALWAYS_ALLOW: Int = 0
}
KOTLIN

cat > "$TMP_DIR/com/sirketadi/videocep/browser/BlankRecoveryState.kt" <<'KOTLIN'
package com.sirketadi.videocep.browser
enum class BlankRecoveryState { IDLE, VERIFYING, HARD_RECREATION }
KOTLIN

cat > "$TMP_DIR/Browser28CoreCheck.kt" <<'KOTLIN'
import com.sirketadi.videocep.browser.*

private var passed = 0
private fun checkContract(name: String, condition: Boolean) {
    check(condition) { "FAILED: $name" }
    passed++
}

fun main() {
    checkContract(
        "only desktop profile has desktop UA",
        ProfileType.entries.all { type ->
            val desktop = BrowserCompatibilityRegistry.profileForType(type).uaMode == "desktop"
            desktop == (type == ProfileType.DESKTOP_COMPATIBILITY)
        },
    )
    checkContract("safe baseline capture empty", BrowserCompatibilityRegistry.SAFE_BASELINE.captureLayers.isEmpty())
    checkContract("safe baseline adblock off", BrowserCompatibilityRegistry.SAFE_BASELINE.adblockMode == "disabled")
    checkContract("safe baseline recovery off", !BrowserCompatibilityRegistry.SAFE_BASELINE.blankRecoveryEnabled)
    checkContract("facebook social profile", BrowserCompatibilityRegistry.profileFor("https://www.facebook.com/reel/1").type == ProfileType.SOCIAL_MEDIA)
    checkContract("google lightweight profile", BrowserCompatibilityRegistry.profileFor("https://www.google.com/search?q=x").type == ProfileType.LIGHTWEIGHT)
    checkContract("vimeo remains mobile", BrowserCompatibilityRegistry.profileFor("https://vimeo.com/1").uaMode == "mobile")
    checkContract("bisect starts pure", BrowserLayerBisectController.steps.first().enabledLayers.isEmpty())
    checkContract("bisect ends full", BrowserLayerBisectController.steps.last().enabledLayers == BrowserCaptureLayer.entries.toSet())
    checkContract("bisect increments deterministically", BrowserLayerBisectController.next(2)?.index == 3)
    checkContract("dns maps correctly", BrowserFailureMapper.fromWebViewError(-2, null) == BrowserFailure.DnsFailure)
    checkContract("timeout maps correctly", BrowserFailureMapper.fromWebViewError(-8, null) == BrowserFailure.Timeout)
    checkContract("http stays WebView", ExternalNavigationPolicy.decide("https://example.com", false) == ExternalNavigationDecision.InWebView)
    checkContract("mailto needs gesture", ExternalNavigationPolicy.decide("mailto:a@b.test", false) is ExternalNavigationDecision.GestureRequired)
    checkContract("mailto opens externally with gesture", ExternalNavigationPolicy.decide("mailto:a@b.test", true) == ExternalNavigationDecision.ExternalApp("mailto"))
    checkContract("javascript rejected", ExternalNavigationPolicy.decide("javascript:alert(1)", true) is ExternalNavigationDecision.Unsafe)
    checkContract(
        "WebView unavailable has actionable message",
        BrowserFailure.WebViewUnavailable(null, null).userMessage().contains("WebView"),
    )
    checkContract(
        "WebView initialization failure stays user-visible",
        BrowserFailure.WebViewInitializationFailed("provider", "1", "RuntimeException")
            .userMessage()
            .contains("başlatılamadı"),
    )
    println("BROWSER_28_CORE_TESTS_PASS count=$passed")
}
KOTLIN

kotlinc \
  "$TMP_DIR/android/webkit/WebSettings.kt" \
  "$TMP_DIR/com/sirketadi/videocep/browser/BlankRecoveryState.kt" \
  app/src/main/java/com/sirketadi/videocep/browser/BrowserRuntimeModels.kt \
  app/src/main/java/com/sirketadi/videocep/browser/BrowserFailureMapper.kt \
  app/src/main/java/com/sirketadi/videocep/browser/BrowserLayerBisectController.kt \
  app/src/main/java/com/sirketadi/videocep/browser/ExternalNavigationPolicy.kt \
  app/src/main/java/com/sirketadi/videocep/browser/BrowserCompatibilityProfile.kt \
  "$TMP_DIR/Browser28CoreCheck.kt" \
  -include-runtime \
  -d "$TMP_DIR/browser28-core.jar"

java -jar "$TMP_DIR/browser28-core.jar"
