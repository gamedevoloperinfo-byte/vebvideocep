import fs from "node:fs";

const read = (path) => fs.readFileSync(path, "utf8");
const requireText = (source, text, label) => {
  if (!source.includes(text)) throw new Error(`Missing browser-28 contract: ${label}`);
};
const forbidText = (source, text, label) => {
  if (source.includes(text)) throw new Error(`Forbidden browser-28 pattern: ${label}`);
};

const profile = read("app/src/main/java/com/sirketadi/videocep/browser/BrowserCompatibilityProfile.kt");
const host = read("app/src/main/java/com/sirketadi/videocep/browser/engine/BrowserWebViewHost.kt");
const settings = read("app/src/main/java/com/sirketadi/videocep/browser/engine/BrowserWebViewSettingsApplier.kt");
const client = read("app/src/main/java/com/sirketadi/videocep/browser/MediaWebViewClient.kt");
const viewModel = read("app/src/main/java/com/sirketadi/videocep/browser/BrowserViewModel.kt");
const screen = read("app/src/main/java/com/sirketadi/videocep/browser/BrowserScreen.kt");
const prewarm = read("app/src/main/java/com/sirketadi/videocep/browser/WebViewPrewarmer.kt");
const js = read("app/src/main/assets/media_capture.js");

const siteStore = read("app/src/main/java/com/sirketadi/videocep/browser/SiteCompatibilityStore.kt");
const benchmark = read("macrobenchmark/src/main/java/com/sirketadi/videocep/macrobenchmark/BrowserStartupBenchmark.kt");
const appManifest = read("app/src/main/AndroidManifest.xml");
const benchmarkManifest = read("macrobenchmark/src/main/AndroidManifest.xml");
const fastWorkflow = read(".github/workflows/android.yml");
const releaseWorkflow = read(".github/workflows/android-release-validation.yml");
const workflow = `${fastWorkflow}\n${releaseWorkflow}`;

for (const text of [
  "SAFE_BASELINE",
  "captureLayers = emptySet()",
  'uaMode = "mobile"',
]) requireText(profile, text, text);

const desktopProfileCount = (profile.match(/uaMode = "desktop"/g) || []).length;
if (desktopProfileCount !== 1) {
  throw new Error(`Expected exactly one desktop-UA profile, found ${desktopProfileCount}`);
}

requireText(host, "BrowserWebViewFactory.create", "canonical WebView factory");
requireText(host, "BrowserWebViewSettingsApplier.apply", "canonical settings applier");
requireText(host, "restoreState", "hard recovery history restore");
requireText(host, "scrollTo(snapshot.scrollX, snapshot.scrollY)", "hard recovery scroll restore");
requireText(settings, "WebSettings.getDefaultUserAgent", "real default UA");
requireText(settings, "profile.type == ProfileType.DESKTOP_COMPATIBILITY", "desktop profile equality");
requireText(prewarm, "BrowserWebViewFactory.currentProvider", "public provider detection warm-up");
requireText(prewarm, "WebViewCompat.startSafeBrowsing", "public Safe Browsing warm-up");
forbidText(prewarm, "WebViewFactory.getProvider", "hidden WebView provider reflection");
forbidText(prewarm, "BrowserWebViewFactory.create(", "hidden startup WebView construction");
forbidText(prewarm, 'loadUrl("about:blank")', "hidden about-blank WebView warm-up");

for (const text of [
  "BrowserLoadState.WaitingForVisualCommit",
  "postVisualStateCallback",
  "onPageCommitVisible",
  "onMainFrameFailure",
  "onReceivedHttpAuthRequest",
  "onFormResubmission",
  "MAX_RESPONSE_PROBES_PER_PAGE = 15",
]) requireText(client, text, text);

requireText(viewModel, "advanceCompatibilityBisect", "layer bisect controller wiring");
requireText(viewModel, "SiteCompatibilityStore(context).clearHost", "explicit normal-mode host reset");
requireText(viewModel, ".effectiveProfile(webView.context, session)", "bisect completion retains learned host result");
requireText(viewModel, "ServiceWorkerMediaCapture.unregister", "safe baseline service-worker shutdown");
requireText(screen, "BrowserLoadOverlay", "loading and main-frame error UI");
requireText(screen, "Güvenli tarayıcı modunda dene", "safe baseline user action");
requireText(screen, "Sonraki katman", "interactive layer bisection UI");
requireText(screen, "Teknik bilgiyi kopyala", "privacy-safe diagnostic export");
requireText(siteStore, "enabledLayersOverride", "exact learned capture-layer state");
requireText(siteStore, "adblockEnabledOverride", "learned adblock state");
requireText(siteStore, "blankRecoveryEnabledOverride", "learned recovery state");
requireText(benchmark, "MacrobenchmarkRule", "macrobenchmark startup measurement");
requireText(benchmark, "BaselineProfileRule", "baseline profile generator");
requireText(appManifest, "<profileable", "profileable benchmark target");
if (!fs.existsSync("app/src/main/baseline-prof.txt")) {
  throw new Error("Missing packaged baseline profile");
}

requireText(client, "delegate.captureLayerEnabled(BrowserCaptureLayer.DOM_MEDIA)", "runtime DOM-layer injection gate");
requireText(client, "visualReadyUrl", "visual readiness dedupe");
requireText(client, "markVisualReady", "single visual-ready transition");
requireText(client, "WEBVIEW_SUBRESOURCE_SSL_ERROR_CANCELLED", "subresource SSL error isolation");
requireText(siteStore, "fun clearHost", "host-level compatibility reset");
forbidText(benchmarkManifest, "WRITE_EXTERNAL_STORAGE", "unnecessary benchmark storage permission");
requireText(workflow, "actions/checkout@v6", "released checkout action major");
requireText(workflow, "assembleRelease", "release compile gate");
requireText(workflow, "bundleRelease", "release bundle gate");
forbidText(workflow, "archive: false", "unsupported artifact input");

for (const token of [
  "__CAPTURE_DOM__",
  "__CAPTURE_FETCH_XHR__",
  "__FACEBOOK_CONTEXT__",
]) requireText(client, token, `injection flag ${token}`);
for (const token of [
  "CAPTURE_DOM_ENABLED",
  "CAPTURE_FETCH_XHR_ENABLED",
  "FACEBOOK_CONTEXT_ENABLED",
  "__videoCepSetCapturePaused",
]) requireText(js, token, `runtime capture flag ${token}`);


const walkKotlin = (dir) => fs.readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
  const path = `${dir}/${entry.name}`;
  return entry.isDirectory() ? walkKotlin(path) : (path.endsWith(".kt") ? [path] : []);
});
for (const path of walkKotlin("app/src/main/java")) {
  if (path.endsWith("browser/engine/BrowserWebViewFactory.kt")) continue;
  if (/\bWebView\s*\(/.test(read(path))) {
    throw new Error(`Direct WebView construction outside canonical factory: ${path}`);
  }
}

const clientDesktopFallbackOnStart = /onPageStarted[\s\S]{0,1500}requestDesktopFallback\(/.test(client);
if (clientDesktopFallbackOnStart) {
  throw new Error("Desktop fallback is still triggered during onPageStarted");
}

console.log("BROWSER_28_CONTRACT_PASS");
