import fs from "node:fs";

const path = "app/src/main/assets/media_capture.js";
const source = fs.readFileSync(path, "utf8");
const requireText = (text, label) => {
  if (!source.includes(text)) throw new Error(`Missing media-capture contract: ${label}`);
};
const forbidText = (text, label) => {
  if (source.includes(text)) throw new Error(`Forbidden media-capture pattern: ${label}`);
};

for (const field of [
  "contextId:",
  "platformMediaId:",
  "postId:",
  "permalink:",
  "requestGroupId:",
  "elementGeneration:",
]) {
  requireText(field, `Facebook FAB field ${field}`);
}
requireText("bridge.reportFacebookDashManifest", "native inline-DASH bridge");
requireText("shouldInspectFacebookResponse(requestUrl, response)", "fetch response filter");
requireText("MAX_FACEBOOK_RESPONSE_CHARS", "response size budget");
requireText("MAX_GRAPHQL_DEPTH", "GraphQL depth budget");
requireText("MAX_GRAPHQL_NODES", "GraphQL node budget");
requireText("cleanupFacebookVideo", "Facebook resource cleanup");
requireText("resources.intersectionObserver.disconnect", "intersection observer cleanup");
requireText("resources.resizeObserver.disconnect", "resize observer cleanup");
requireText("window.__videoCepCaptureFacebookContext", "targeted capture API");
requireText("mediaObserver.observe(document.documentElement", "root mutation observer");

forbidText("URL.createObjectURL", "blob DASH transport");
forbidText('querySelectorAll("*")', "full DOM wildcard scan");

const fullDocumentScans = (source.match(/inspectRoot\(document\)/g) || []).length;
if (fullDocumentScans !== 1) {
  throw new Error(`Expected exactly one initial full media scan, found ${fullDocumentScans}`);
}

const fetchStart = source.indexOf("window.fetch = async function");
const fetchEnd = source.indexOf("const originalOpen", fetchStart);
const fetchBlock = source.slice(fetchStart, fetchEnd);
if (fetchStart < 0 || !fetchBlock.includes("shouldInspectFacebookResponse")) {
  throw new Error("Facebook fetch hook is not filter-gated");
}
if (fetchBlock.indexOf("shouldInspectFacebookResponse") > fetchBlock.indexOf("clone.text()")) {
  throw new Error("Fetch body is read before response filtering");
}

const facebookReporterStart = source.indexOf("const reportFacebookContextCandidate");
const facebookReporterEnd = source.indexOf("const inspectPlayerConfig", facebookReporterStart);
const facebookReporter = source.slice(facebookReporterStart, facebookReporterEnd);
if (facebookReporter.includes("currentPlaybackSessionId")) {
  throw new Error("Facebook context reporter still falls back to the global playback session");
}

console.log("MEDIA_CAPTURE_CONTRACT_PASS");
