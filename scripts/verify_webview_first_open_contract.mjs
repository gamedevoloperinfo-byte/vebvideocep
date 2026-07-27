import fs from "node:fs";

const read = (path) => fs.readFileSync(path, "utf8");
const requireText = (source, text, label) => {
  if (!source.includes(text)) throw new Error(`WEBVIEW_FIRST_OPEN_CONTRACT_FAIL ${label}: missing ${text}`);
};
const forbidText = (source, text, label) => {
  if (source.includes(text)) throw new Error(`WEBVIEW_FIRST_OPEN_CONTRACT_FAIL ${label}: forbidden ${text}`);
};

const factory = read("app/src/main/java/com/sirketadi/videocep/browser/engine/BrowserWebViewFactory.kt");
const host = read("app/src/main/java/com/sirketadi/videocep/browser/engine/BrowserWebViewHost.kt");
const screen = read("app/src/main/java/com/sirketadi/videocep/browser/BrowserScreen.kt");
const viewModel = read("app/src/main/java/com/sirketadi/videocep/browser/BrowserViewModel.kt");
const chrome = read("app/src/main/java/com/sirketadi/videocep/browser/MediaWebChromeClient.kt");
const prewarm = read("app/src/main/java/com/sirketadi/videocep/browser/WebViewPrewarmer.kt");
const runtime = read("app/src/main/java/com/sirketadi/videocep/browser/BrowserRuntimeModels.kt");
const gradle = read("app/build.gradle.kts");
const manifest = read("app/src/main/AndroidManifest.xml");
const fastWorkflow = read(".github/workflows/android.yml");
const releaseWorkflow = read(".github/workflows/android-release-validation.yml");

for (const [text, label] of [
  ["fun createSafely", "guarded canonical constructor"],
  ["WebViewCompat.getCurrentWebViewPackage", "provider diagnostics"],
  ["WEBVIEW_CONSTRUCTOR_FAILED", "constructor failure logging"],
  ["if (error is ThreadDeath || error is VirtualMachineError) throw error", "VM-failure boundary"],
  ["WebViewInitializationException", "typed initialization failure"],
]) requireText(factory, text, label);

requireText(host, "BrowserWebViewFactory.create(activityContext, purpose)", "host uses canonical guarded factory");
requireText(screen, "val holder = FrameLayout(activityContext)", "stable AndroidView holder");
requireText(screen, "WEBVIEW_VISIBLE_CREATION_FAILED", "visible constructor error mapping");
requireText(screen, "BrowserFailure.WebViewInitializationFailed", "visible initialization failure UI");
requireText(screen, "activeSession.webViewGeneration != requestGeneration", "async generation guard");
forbidText(screen, "activeSession.webViewGeneration != activeSession.webViewGeneration", "impossible self-comparison");
forbidText(screen, "key(session.webViewGeneration)", "redundant inner AndroidView key");

requireText(viewModel, "WEBVIEW_CREATION_RETRY_REQUESTED", "retry recreates missing WebView");
requireText(viewModel, "session.webViewGeneration++", "generation-based guarded retry");
requireText(chrome, "POPUP_WEBVIEW_CREATION_FAILED", "popup constructor boundary");
requireText(chrome, "override fun onRenderProcessGone", "popup renderer handler");
requireText(prewarm, "WebViewCompat.startSafeBrowsing", "non-constructor prewarm");
forbidText(prewarm, "BrowserWebViewFactory.create(", "startup hidden WebView constructor");

requireText(runtime, "WebViewUnavailable", "provider-unavailable failure type");
requireText(runtime, "WebViewInitializationFailed", "provider-init failure type");
requireText(gradle, "targetSdk = 36", "source target SDK" );
requireText(gradle, 'manifestPlaceholders["appLabel"] = "VideoCep Test"', "distinct debug launcher label");
requireText(manifest, 'android:label="${appLabel}"', "manifest build label provenance");
requireText(fastWorkflow, "manifest target-sdk", "built-APK target verification");
requireText(fastWorkflow, "build-provenance.txt", "artifact provenance file");
requireText(fastWorkflow, "verify_webview_first_open_contract.mjs", "CI first-open guard");

if (!fs.existsSync("app/src/androidTest/java/com/sirketadi/videocep/WebViewFirstOpenSmokeTest.kt")) {
  throw new Error("WEBVIEW_FIRST_OPEN_CONTRACT_FAIL missing instrumentation smoke test");
}
const smokeTest = read("app/src/androidTest/java/com/sirketadi/videocep/WebViewFirstOpenSmokeTest.kt");
requireText(smokeTest, 'onNodeWithText("Facebook").performClick()', "first shortcut device smoke test");
requireText(smokeTest, "applicationInfo.targetSdkVersion", "installed target SDK assertion");
requireText(releaseWorkflow, "assembleDebugAndroidTest", "manual release instrumentation compile gate");

console.log("WEBVIEW_FIRST_OPEN_CONTRACT_PASS");
