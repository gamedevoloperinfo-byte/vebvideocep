# VideoCep

VideoCep is an Android 8+ browser, media detector, download manager, and offline
player for DRM-free media that the user owns or is authorized to download.

## Current foundation

- Jetpack Compose and Material 3 phone/tablet shell
- Secure WebView with Safe Browsing, HTTPS-only networking, and local ad rules
- Network and DOM media candidate detection
- Direct, HLS, and DASH variant resolution
- Instagram direct-link production resolver with public-first and optional local WebView-session fallback
- DRM and ContentProtection rejection
- Task-scoped encrypted request headers using Android Keystore
- WorkManager downloads to the public Downloads/VideoCep directory
- Media3 adaptive stream export and internal playback
- Turkish and English UI
- GitHub Actions debug APK builds

## Legal and security boundaries

VideoCep does not bypass DRM, automate CAPTCHA or anti-bot challenges, load
executable extensions, or ship source-specific extractors for services that
prohibit downloading. Do not use it to infringe copyright or violate a service's
terms.

Sensitive cookies and authorization headers are never logged. Instagram login forms are not read; optional Instagram session cookies remain on the device and can be cleared from Settings. They are encrypted
on device for the lifetime of one download task and removed on completion,
terminal failure, or user cancellation.

## Build

    ./gradlew testDebugUnitTest lintDebug assembleDebug

The project targets Android 16 (API 36), uses JDK 17, and builds with the checked-in
Gradle Wrapper.
