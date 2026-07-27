import fs from "node:fs";
import path from "node:path";

const read = (file) => fs.readFileSync(file, "utf8");
const requireFile = (file) => {
  if (!fs.existsSync(file)) throw new Error(`Missing Instagram-26 file: ${file}`);
  return read(file);
};
const requireText = (source, text, label) => {
  if (!source.includes(text)) throw new Error(`Missing Instagram-26 contract: ${label}`);
};
const forbidText = (source, text, label) => {
  if (source.includes(text)) throw new Error(`Forbidden Instagram-26 pattern: ${label}`);
};

const root = "app/src/main/java/com/sirketadi/videocep";
const instagramDir = `${root}/browser/instagram`;
for (const name of [
  "InstagramDownloadCoordinator.kt",
  "InstagramUrlNormalizer.kt",
  "InstagramSessionProvider.kt",
  "InstagramPublicResolver.kt",
  "InstagramAuthenticatedResolver.kt",
  "InstagramResponseParser.kt",
  "InstagramResolutionRecipe.kt",
  "InstagramDownloadState.kt",
  "InstagramMediaResult.kt",
  "InstagramMediaVariant.kt",
  "InstagramError.kt",
]) requireFile(`${instagramDir}/${name}`);

if (fs.existsSync(`${root}/browser/InstagramLinkResolver.kt`)) {
  throw new Error("Legacy InstagramLinkResolver still exists");
}

const screen = requireFile(`${root}/browser/BrowserScreen.kt`);
const session = requireFile(`${instagramDir}/InstagramSessionProvider.kt`);
const normalizer = requireFile(`${instagramDir}/InstagramUrlNormalizer.kt`);
const parser = requireFile(`${instagramDir}/InstagramResponseParser.kt`);
const coordinator = requireFile(`${instagramDir}/InstagramDownloadCoordinator.kt`);
const recipe = requireFile(`${instagramDir}/InstagramResolutionRecipe.kt`);
const adapter = requireFile(`${instagramDir}/InstagramMediaAdapter.kt`);
const client = requireFile(`${root}/browser/MediaWebViewClient.kt`);
const contextStore = requireFile(`${root}/browser/SiteRequestContextStore.kt`);
const worker = requireFile(`${root}/download/VideoDownloadWorker.kt`);
const enqueuer = requireFile(`${root}/download/DownloadEnqueuer.kt`);
const sessionStore = requireFile(`${root}/download/SessionHeaderStore.kt`);
const settings = requireFile(`${root}/settings/SettingsScreen.kt`);
const mainActivity = requireFile(`${root}/MainActivity.kt`);
const mainScreen = requireFile(`${root}/ui/MainScreen.kt`);
const manifest = requireFile("app/src/main/AndroidManifest.xml");
const gradle = requireFile("app/build.gradle.kts");
const workflow = requireFile(".github/workflows/android.yml");
const privacy = requireFile("PRIVACY.md");

for (const token of [
  "instagramVariants",
  "InstagramDownloadCoordinator",
  "InstagramDownloadState.ValidatingUrl",
  "InstagramDownloadState.ResolvingPublic",
  "InstagramDownloadState.ResolvingWithSession",
  "InstagramDownloadState.LoginRequired",
  "InstagramRequestContext.isInstagramPageHost",
  "state.reason.userMessage()",
  "instagramTarget",
  "rightsConfirmationAccepted",
  "instagramRequestGeneration",
  "DownloadSheetSource.INSTAGRAM",
]) requireText(screen, token, `BrowserScreen ${token}`);
forbidText(screen, "InstagramLinkResolver", "legacy resolver usage");
forbidText(screen, "captured = emptyMap()", "empty Instagram request context");

for (const token of [
  "CookieManager",
  "SiteRequestContextStore",
  "X-CSRFToken",
  "X-IG-App-ID",
  "X-ASBD-ID",
  "DEFAULT_CONTEXT_TTL_MS",
  "isInstagramMediaHost",
  "clearInstagramSession",
]) requireText(session, token, `session provider ${token}`);
requireText(session, 'put("Cookie", it)', "target-bound page/media cookie transfer");
const manifestHeaderBlock = session.slice(
  session.indexOf("fun headersForManifestSegments"),
  session.indexOf("fun headersForMedia"),
);
forbidText(manifestHeaderBlock, 'put("Cookie"', "Instagram page cookie leaking into DASH CDN headers");

for (const token of [
  "maxRedirects",
  "UnsafeInstagramRedirect",
  "TooManyInstagramRedirects",
  "parseCanonicalInstagramUrl",
  "uri.userInfo",
  "uri.port",
]) requireText(normalizer, token, `normalizer ${token}`);
for (const forbidden of ["file:", "javascript:", "content:", "data:"]) {
  // These are intentionally absent from accepted schemes; no parser fallback may add them.
  if (normalizer.includes(`scheme.equals(\"${forbidden.slice(0, -1)}`)) {
    throw new Error(`Unsafe scheme accepted: ${forbidden}`);
  }
}

for (const token of [
  "JSONTokener",
  "MAX_JSON_DEPTH",
  "MAX_JSON_NODES",
  "carousel",
  "dash_manifest",
  "video_versions",
  "RegionRestricted",
  "isAllowedMediaUrl",
]) requireText(parser, token, `structured parser ${token}`);
forbidText(parser, "URL.createObjectURL", "blob manifest transport");

for (const token of [
  "ResolvingPublic",
  "ResolvingWithSession",
  "resolveWithSessionOrPrompt",
  "selectRecipeVariant",
  "operationGeneration",
  "sessionMayHelp",
  "reason = error",
]) requireText(coordinator, token, `coordinator ${token}`);

requireText(normalizer, "extractCanonicalFromHtml", "share canonical extraction");
requireText(normalizer, "MAX_REDIRECT_HTML_BYTES", "bounded redirect body");
requireText(coordinator, "is IOException -> InstagramError.NetworkUnavailable", "network error mapping");

for (const token of [
  "sameDownloadIdentity",
  "parseCanonicalInstagramUrl",
  "MAX_RECIPE_JSON_LENGTH",
]) requireText(recipe, token, `recipe ${token}`);
forbidText(recipe, "Cookie", "cookie in refresh recipe");
forbidText(recipe, "csrf", "CSRF in refresh recipe");
for (const token of ["isSafeInlineDashManifest", "MAX_INLINE_DASH_URLS", "evil.example"]) {
  // evil.example appears only in the unit fixture, not production.
  if (token !== "evil.example") requireText(adapter, token, `inline DASH safety ${token}`);
}
requireText(adapter, "cdninstagram.com", "inline DASH CDN allowlist");

requireText(client, "isSensitiveInstagramPage", "login/challenge capture isolation");
requireText(client, "return@measureIntercept null", "sensitive page fail-open");
requireText(contextStore, 'FAMILY_INSTAGRAM = "instagram"', "separate Instagram context family");
requireText(contextStore, 'FAMILY_FACEBOOK = "facebook"', "separate Facebook context family");
requireText(contextStore, "reusableHeadersForTarget", "target-origin header filtering");
requireText(contextStore, "injecting CSRF/app/authorization headers", "cross-origin token replay guard");
forbidText(contextStore, '"meta"', "shared Meta context family");

for (const token of [
  "InstagramDownloadRefreshResolver",
  "allowInstagramRefresh",
  "refreshInstagramSource",
  "responseCode == 401 || responseCode == 403 || responseCode == 410",
]) requireText(worker, token, `worker recovery ${token}`);
requireText(sessionStore, "instagramRecipe", "encrypted session recipe storage");
requireText(enqueuer, "sameDownloadIdentity", "Instagram duplicate identity");
requireText(settings, "Instagram oturumunu temizle", "session clearing UI");
requireText(settings, "Kullanım onayını yeniden göster", "rights confirmation reset UI");
requireText(settings, "requestContextStore.clearFor", "in-memory Instagram context clearing");

requireText(mainActivity, "requestToken", "single state-based intent delivery");
requireText(mainScreen, "LaunchedEffect(requestToken)", "intent consumption by token");
forbidText(mainScreen, "addOnNewIntentListener", "duplicate intent listener");

forbidText(manifest, "MANAGE_EXTERNAL_STORAGE", "all-files access");
forbidText(manifest, "DownloadNotifyForegroundService", "sticky custom foreground service");
requireText(manifest, "FOREGROUND_SERVICE_DATA_SYNC", "dataSync FGS permission");
requireText(manifest, "SystemForegroundService", "WorkManager foreground service");
requireText(gradle, "compileSdk = 36", "compile SDK 36");
requireText(gradle, "targetSdk = 36", "target SDK 36");
requireText(gradle, "isMinifyEnabled = true", "release minification");
requireText(gradle, "isShrinkResources = true", "release resource shrinking");
requireText(workflow, "verify_instagram_26_contract.mjs", "Instagram CI contract gate");
requireText(privacy, "Instagram", "Instagram privacy disclosure");
requireText(privacy, "Ağ hatası gibi yeniden denenebilir durumlarda", "accurate encrypted session retention disclosure");

const allMainFiles = [];
const walk = (dir) => {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full);
    else allMainFiles.push(full);
  }
};
walk("app/src/main");
for (const file of allMainFiles.filter((it) => /\.(kt|xml)$/.test(it))) {
  const source = read(file);
  if (/handler\s*\.\s*proceed\s*\(\s*\)/.test(source)) {
    throw new Error(`SSL proceed found: ${file}`);
  }
  if (/HostnameVerifier\s*\{\s*_,\s*_\s*->\s*true/.test(source)) {
    throw new Error(`Trust-all hostname verifier found: ${file}`);
  }
}

console.log("INSTAGRAM_26_CONTRACT_PASS");
