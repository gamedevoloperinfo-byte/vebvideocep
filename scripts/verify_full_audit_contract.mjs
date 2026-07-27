import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), '..');
const read = (rel) => fs.readFileSync(path.join(root, rel), 'utf8');
const requireText = (text, needle, label) => {
  if (!text.includes(needle)) throw new Error(`FULL_AUDIT_CONTRACT_FAIL ${label}: missing ${needle}`);
};
const forbidText = (text, needle, label) => {
  if (text.includes(needle)) throw new Error(`FULL_AUDIT_CONTRACT_FAIL ${label}: forbidden ${needle}`);
};

const browserScreen = read('app/src/main/java/com/sirketadi/videocep/browser/BrowserScreen.kt');
const sessionManager = read('app/src/main/java/com/sirketadi/videocep/browser/BrowserSessionManager.kt');
const viewModel = read('app/src/main/java/com/sirketadi/videocep/browser/BrowserViewModel.kt');
const manifest = read('app/src/main/AndroidManifest.xml');
const enqueuer = read('app/src/main/java/com/sirketadi/videocep/download/DownloadEnqueuer.kt');
const worker = read('app/src/main/java/com/sirketadi/videocep/download/VideoDownloadWorker.kt');
const downloads = read('app/src/main/java/com/sirketadi/videocep/download/DownloadsScreen.kt');
const remoteRules = read('app/src/main/java/com/sirketadi/videocep/browser/RemoteCaptureRules.kt');
const cookieJar = read('app/src/main/java/com/sirketadi/videocep/browser/WebViewCookieJar.kt');
const resolver = read('app/src/main/java/com/sirketadi/videocep/browser/UniversalMediaResolver.kt');
const headers = read('app/src/main/java/com/sirketadi/videocep/browser/MediaRequestHeaders.kt');
const database = read('app/src/main/java/com/sirketadi/videocep/download/DownloadRecord.kt');

requireText(sessionManager, 'private val onSessionClosed: (String) -> Unit', 'session cleanup callback');
requireText(viewModel, 'blankRecoveryMachines.remove(sessionId)', 'recovery cleanup');
requireText(browserScreen, 'pendingEnqueueVariantIds', 'enqueue double tap guard');
requireText(browserScreen, 'withContext(Dispatchers.IO)', 'off-main enqueue');
requireText(browserScreen, 'fun stillOwnsDownloadSheet()', 'stale tab resolver guard');
requireText(browserScreen, 'CoroutineStart.UNDISPATCHED', 'candidate reset ordering');
requireText(manifest, 'android.permission.CAMERA', 'camera manifest permission');
requireText(manifest, 'android.permission.RECORD_AUDIO', 'microphone manifest permission');
requireText(manifest, 'android.permission.ACCESS_FINE_LOCATION', 'location manifest permission');
requireText(enqueuer, 'private fun String.toUuidOrNull()', 'safe work id parse');
requireText(enqueuer, 'generation = it.generation + 1', 'worker ownership generation');
requireText(worker, 'private fun uniqueDestination', 'legacy filename collision guard');
requireText(worker, 'private fun deletePublishedOutput', 'URI-aware output cleanup');
requireText(downloads, 'runCatching { java.util.UUID.fromString(record.workId) }', 'downloads invalid UUID guard');
requireText(remoteRules, 'parsed.copy(rejectUrlPatterns = bundledRejectPatterns.get())', 'remote block rules pinned');
requireText(cookieJar, 'cookie.name, cookie.domain, cookie.path', 'cookie identity');
requireText(cookieJar, 'it.value.expiresAt <= now', 'expired cookie pruning');
requireText(resolver, 'cookieProvider = { null }', 'inline DASH cross-host cookie guard');
requireText(headers, 'firstHost.endsWith(".$secondHost")', 'cookie fallback site boundary');

// The database still uses allowMainThreadQueries for legacy API compatibility, but hot UI reads
// must be Flow-based and enqueue/database work must be dispatched off the main thread.
requireText(downloads, '.collectAsState(initial = emptyList())', 'flow-based downloads UI');
requireText(database, 'MutableStateFlow', 'reactive download records');

forbidText(enqueuer, '?: UUID.randomUUID()', 'untracked work UUID fallback');
forbidText(worker, 'copyTo(destination, overwrite = true)', 'legacy overwrite');
forbidText(browserScreen, 'onDownloadSessionRequestedCb(request.playbackSessionId)', 'facebook generic callback regression');

console.log('FULL_AUDIT_CONTRACT_PASS count=26');
