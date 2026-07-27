package com.sirketadi.videocep.browser

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.Toast
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import com.sirketadi.videocep.R
import com.sirketadi.videocep.download.DownloadEnqueuer
import com.sirketadi.videocep.browser.instagram.InstagramAuthenticatedResolver
import com.sirketadi.videocep.browser.instagram.InstagramCoordinatorResult
import com.sirketadi.videocep.browser.instagram.InstagramDownloadCoordinator
import com.sirketadi.videocep.browser.instagram.InstagramDownloadState
import com.sirketadi.videocep.browser.instagram.InstagramError
import com.sirketadi.videocep.browser.instagram.InstagramMediaAdapter
import com.sirketadi.videocep.browser.instagram.InstagramPublicResolver
import com.sirketadi.videocep.browser.instagram.InstagramRequestContext
import com.sirketadi.videocep.browser.instagram.InstagramResponseParser
import com.sirketadi.videocep.browser.instagram.InstagramSessionProvider
import com.sirketadi.videocep.browser.instagram.InstagramUrlNormalizer
import com.sirketadi.videocep.browser.instagram.userMessage
import com.sirketadi.videocep.settings.AppSettings
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.URI
import java.util.UUID
import org.json.JSONObject

private const val FACEBOOK_TARGETED_CAPTURE_TTL_MS = 5_000L
private const val FACEBOOK_TARGETED_CAPTURE_POLL_MS = 500L
private const val FACEBOOK_TARGETED_CAPTURE_MAX_POLLS = 8

private enum class DownloadSheetSource { BROWSER, INSTAGRAM }

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    initialUrl: String?,
    modifier: Modifier = Modifier,
    onSettingsClick: () -> Unit = {},
    onDownloadsClick: () -> Unit = {},
    onInstagramConsumed: () -> Unit = {},
) {
    RecompositionTracker("BROWSER_PERF_SCREEN_SUMMARY")
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { AppSettings(context) }
    val siteCompatibilityStore = remember { SiteCompatibilityStore(context) }
    val resolver = remember {
        UniversalMediaResolver(NetworkMediaResolver(MediaHttpClientFactory.create()))
    }
    val viewModel: BrowserViewModel = viewModel()
    val instagramHttpClient = remember { MediaHttpClientFactory.create() }
    val instagramSessionProvider = remember(context, viewModel) {
        InstagramSessionProvider(
            appContext = context.applicationContext,
            userAgentProvider = {
                viewModel.sessionManager.sessions
                    .asSequence()
                    .filter { InstagramRequestContext.isInstagramPageHost(it.pageUrl) }
                    .maxByOrNull(BrowserSession::lastUsedTime)
                    ?.webViewInstance
                    ?.settings
                    ?.userAgentString
                    ?: viewModel.sessionManager.activeSession
                        ?.webViewInstance
                        ?.settings
                        ?.userAgentString
            },
            contextStoreProvider = {
                viewModel.sessionManager.sessions
                    .asSequence()
                    .filter { InstagramRequestContext.isInstagramPageHost(it.pageUrl) }
                    .maxByOrNull(BrowserSession::lastUsedTime)
                    ?.requestContextStore
            },
        )
    }
    val instagramCoordinator = remember(instagramHttpClient, instagramSessionProvider) {
        val parser = InstagramResponseParser()
        InstagramDownloadCoordinator(
            normalizer = InstagramUrlNormalizer(instagramHttpClient),
            publicResolver = InstagramPublicResolver(
                client = instagramHttpClient,
                parser = parser,
                sessionProvider = instagramSessionProvider,
            ),
            authenticatedResolver = InstagramAuthenticatedResolver(
                client = instagramHttpClient,
                parser = parser,
                sessionProvider = instagramSessionProvider,
            ),
            sessionProvider = instagramSessionProvider,
            adapter = InstagramMediaAdapter(),
        )
    }
    val instagramState by instagramCoordinator.state.collectAsState()
    val sharedInstagramUrl = remember(initialUrl) { extractInstagramUrl(initialUrl) }
    var showInstagramLinkSheet by remember { mutableStateOf(false) }
    var instagramLinkText by remember { mutableStateOf("") }
    val instagramVariants = remember { mutableStateListOf<MediaVariant>() }
    var instagramRequestGeneration by remember { mutableStateOf(0L) }
    var downloadSheetSource by remember { mutableStateOf(DownloadSheetSource.BROWSER) }

    androidx.compose.runtime.LaunchedEffect(initialUrl) {
        if (initialUrl == "videocep://open_instagram") {
            instagramLinkText = ""
            showInstagramLinkSheet = true
            onInstagramConsumed()
        } else {
            viewModel.init(if (sharedInstagramUrl == null) initialUrl else null)
            if (sharedInstagramUrl != null) {
                instagramLinkText = sharedInstagramUrl
                showInstagramLinkSheet = true
            }
            if (!initialUrl.isNullOrBlank()) {
                onInstagramConsumed()
            }
        }
    }


    val activeSessionId = viewModel.sessionManager.activeSessionId
    val activeSession = viewModel.sessionManager.activeSession

    val variants = activeSession?.variants ?: remember { mutableStateListOf() }
    val capturedSubtitles = activeSession?.capturedSubtitles ?: remember { mutableStateListOf() }
    val activeVideoSessions = activeSession?.activeVideoSessions ?: remember { mutableStateMapOf() }
    val bridgeName = activeSession?.bridgeName ?: "fallback"
    val injectionScript = remember {
        context.assets.open("media_capture.js").bufferedReader().use { it.readText() }
    }

    var showSheet by remember { mutableStateOf(false) }
    var showTabSwitcher by remember { mutableStateOf(false) }
    var resolving by remember { mutableStateOf(false) }
    var resolverMessage by remember { mutableStateOf<String?>(null) }
    var targetPlaybackSessionId by remember { mutableStateOf<String?>(null) }
    var targetMediaContextId by remember { mutableStateOf<String?>(null) }
    var pendingVariant by remember { mutableStateOf<MediaVariant?>(null) }
    var rightsDialogVariant by remember { mutableStateOf<MediaVariant?>(null) }
    var selectedSubtitleId by remember { mutableStateOf<String?>(null) }
    var subtitleMenuExpanded by remember { mutableStateOf(false) }
    var fullScreenView by remember { mutableStateOf<View?>(null) }
    var fullscreenCallback by remember {
        mutableStateOf<WebChromeClient.CustomViewCallback?>(null)
    }

    val exitFullscreen: () -> Unit = remember {
        {
            val callback = fullscreenCallback
            fullScreenView = null
            fullscreenCallback = null
            callback?.onCustomViewHidden()
        }
    }

    BackHandler(enabled = fullScreenView != null, onBack = exitFullscreen)

    val currentGeneration = activeSession?.webViewGeneration
    val recordCandidate: (MediaCandidate) -> Unit = remember(activeSessionId, currentGeneration) {
        { candidate: MediaCandidate ->
            activeSession?.let { session ->
                if (session.webViewGeneration == currentGeneration) {
                    session.facebookRequestContextRegistry.registerCandidate(candidate)
                    session.candidateStore.recordCandidate(
                        candidate, 
                        session.candidateStore.getCurrentSessionGeneration()
                    )
                } else {
                    DebugLogger.log("RENDERER_STALE_CALLBACK_IGNORED", "sessionId=${session.sessionId} | callbackGeneration=$currentGeneration")
                }
            }
        }
    }

    val recordSubtitle: (MediaSubtitle) -> Unit = remember(activeSessionId, currentGeneration) {
        { subtitle: MediaSubtitle ->
            activeSession?.let { session ->
                if (session.webViewGeneration == currentGeneration) {
                    val index = capturedSubtitles.indexOfFirst { it.stableId == subtitle.stableId }
                    if (index >= 0) {
                        val existing = capturedSubtitles[index]
                        capturedSubtitles[index] = subtitle.copy(
                            headers = existing.headers + subtitle.headers,
                            label = subtitle.label.takeIf(String::isNotBlank) ?: existing.label,
                            language = subtitle.language ?: existing.language,
                            isDefault = subtitle.isDefault || existing.isDefault,
                        )
                    } else {
                        capturedSubtitles.add(subtitle)
                    }
                } else {
                    DebugLogger.log("RENDERER_STALE_CALLBACK_IGNORED", "sessionId=${session.sessionId} | callbackGeneration=$currentGeneration")
                }
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(activeSessionId, activeSession?.candidateStore) {
        val session = activeSession ?: return@LaunchedEffect
        val semaphore = Semaphore(2)
        session.candidateStore.acceptedCandidates.collect { candidate ->
            val acceptedGeneration = session.candidateStore.getCurrentSessionGeneration()
            launch {
                semaphore.withPermit {
                    val contextualHeaders = MediaRequestHeaders.build(
                        captured = candidate.headers,
                        mediaUrl = candidate.url,
                        pageUrl = candidate.pageUrl,
                        userAgent = session.webViewInstance?.settings?.userAgentString
                            ?: WebSettings.getDefaultUserAgent(context),
                        cookieProvider = { url ->
                            CookieManager.getInstance().getCookie(url)
                        },
                    )
                    val eagerResult = resolver.resolve(
                        candidates = listOf(candidate.copy(headers = contextualHeaders)),
                        capturedSubtitles = session.capturedSubtitles,
                        userAgent = session.webViewInstance?.settings?.userAgentString.orEmpty(),
                        currentMediaTitle = session.webViewInstance?.title
                            ?.trim()
                            ?.takeIf(String::isNotBlank),
                        cookieProvider = { url ->
                            CookieManager.getInstance().getCookie(url)
                        },
                    )
                    if (
                        acceptedGeneration !=
                        session.candidateStore.getCurrentSessionGeneration()
                    ) {
                        DebugLogger.log(
                            "EAGER_RESOLVER_STALE_RESULT_IGNORED",
                            "sessionId=${session.sessionId} | candidateId=${candidate.id}",
                        )
                        return@withPermit
                    }
                    eagerResult.variants.forEach { variant ->
                        val index = session.variants.indexOfFirst {
                            it.stableId == variant.stableId
                        }
                        if (index >= 0) {
                            session.variants[index] = variant
                        } else {
                            session.variants.add(variant)
                        }
                    }
                    if (eagerResult.variants.isNotEmpty()) {
                        DebugLogger.log(
                            "EAGER_RESOLVER_READY",
                            "sessionId=${session.sessionId} | candidateId=${candidate.id} | variants=${eagerResult.variants.size}",
                        )
                    }
                }
            }
        }
    }

    val enqueuedVariantIds = remember { mutableStateListOf<String>() }
    val pendingEnqueueVariantIds = remember { mutableStateListOf<String>() }
    var pendingNotificationVariant by remember { mutableStateOf<MediaVariant?>(null) }

    val performEnqueue: (MediaVariant) -> Unit = remember(
        activeSessionId,
        settings.wifiOnly,
        instagramCoordinator,
        downloadSheetSource,
    ) {
        enqueue@{ downloadVariant ->
            if (downloadVariant.stableId in pendingEnqueueVariantIds) {
                Toast.makeText(
                    context,
                    "Bu kalite zaten indirme sırasına alınıyor.",
                    Toast.LENGTH_SHORT,
                ).show()
                return@enqueue
            }

            val enqueueSessionId = activeSessionId
            val enqueueSource = downloadSheetSource
            pendingEnqueueVariantIds.add(downloadVariant.stableId)
            viewModel.viewModelScope.launch {
                val workResult = runCatching {
                    withContext(Dispatchers.IO) {
                        DownloadEnqueuer.enqueue(
                            context,
                            downloadVariant,
                            settings.wifiOnly,
                        )
                    }
                }
                pendingEnqueueVariantIds.remove(downloadVariant.stableId)

                val workId = workResult.getOrElse { error ->
                    DebugLogger.log(
                        "DOWNLOAD_ENQUEUE_FAILED",
                        "type=${error.javaClass.simpleName}",
                    )
                    Toast.makeText(
                        context,
                        "İndirme başlatılamadı. Lütfen tekrar deneyin.",
                        Toast.LENGTH_LONG,
                    ).show()
                    return@launch
                }
                if (!enqueuedVariantIds.contains(downloadVariant.stableId)) {
                    enqueuedVariantIds.add(downloadVariant.stableId)
                }

                val recipe = downloadVariant.instagramRecipe
                if (recipe != null) {
                    instagramCoordinator.markSuccess(listOf(workId.toString()))
                }

                // A Keystore/Room/WorkManager operation can finish after the user
                // switched tabs or opened a different sheet. Never close or mutate
                // the new tab's UI from the old enqueue result.
                val stillOwnsSheet =
                    viewModel.sessionManager.activeSessionId == enqueueSessionId &&
                        downloadSheetSource == enqueueSource
                if (!stillOwnsSheet) {
                    Toast.makeText(context, R.string.download, Toast.LENGTH_SHORT).show()
                    return@launch
                }

                if (recipe != null) {
                    val carouselItemCount = instagramVariants
                        .mapNotNull { it.instagramRecipe?.mediaIndex }
                        .distinct()
                        .size
                    if (carouselItemCount > 1) {
                        Toast.makeText(
                            context,
                            "Medya ${recipe.mediaIndex + 1} indirme sırasına alındı. Diğer medya öğelerini de seçebilirsiniz.",
                            Toast.LENGTH_LONG,
                        ).show()
                    } else {
                        Toast.makeText(context, R.string.download, Toast.LENGTH_SHORT).show()
                        showSheet = false
                        instagramVariants.clear()
                        downloadSheetSource = DownloadSheetSource.BROWSER
                    }
                } else {
                    Toast.makeText(context, R.string.download, Toast.LENGTH_SHORT).show()
                    showSheet = false
                }
            }
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        pendingNotificationVariant?.let(performEnqueue)
        pendingNotificationVariant = null
    }

    val enqueueAfterNotificationPermission: (MediaVariant) -> Unit = remember(
        activeSessionId,
        performEnqueue,
    ) {
        { downloadVariant ->
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingNotificationVariant = downloadVariant
                Toast.makeText(
                    context,
                    "İndirme ilerlemesini ve durdurma işlemlerini göstermek için bildirim izni isteniyor",
                    Toast.LENGTH_LONG,
                ).show()
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                performEnqueue(downloadVariant)
            }
        }
    }

    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingVariant
        pendingVariant = null
        if (granted && pending != null) {
            enqueueAfterNotificationPermission(pending)
        } else if (!granted) {
            Toast.makeText(
                context,
                "Depolama izni verilmediği için indirme başlatılamadı",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val enqueueWithPermissions: (MediaVariant) -> Unit = remember(
        activeSessionId,
        enqueueAfterNotificationPermission,
    ) {
        { downloadVariant ->
            if (
                Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingVariant = downloadVariant
                storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                enqueueAfterNotificationPermission(downloadVariant)
            }
        }
    }

    val enqueue: (MediaVariant) -> Unit = remember(
        activeSessionId,
        selectedSubtitleId,
        settings.rightsConfirmationAccepted,
        enqueueWithPermissions,
    ) {
        { variant ->
            if (enqueuedVariantIds.contains(variant.stableId)) {
                Toast.makeText(
                    context,
                    "İndirme sırasına alındı",
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                val selectedSubtitle = (variant.subtitles + capturedSubtitles).firstOrNull {
                    it.stableId == selectedSubtitleId
                }
                val downloadVariant = variant.copy(selectedSubtitle = selectedSubtitle)
                if (!settings.rightsConfirmationAccepted) {
                    rightsDialogVariant = downloadVariant
                } else {
                    if (downloadVariant.instagramRecipe != null) {
                        instagramCoordinator.markEnqueuing(1)
                    }
                    enqueueWithPermissions(downloadVariant)
                }
            }
        }
    }

    val openDownloadSheet: (String?) -> Unit = remember(activeSessionId) {
        { requestedSessionId ->
            val session = activeSession
            if (session != null) {
                val latestPlayingSessionId = session.activeVideoSessions.values
                    .filter {
                        it.visible && (it.event == "play" || it.event == "playing")
                    }
                    .maxByOrNull(ActiveVideoSession::time)
                    ?.playbackSessionId
                val selectedSessionId = requestedSessionId ?: latestPlayingSessionId
                // Only a per-video button pins the sheet to an exact session.
                // The global FAB may safely fall back to the newest populated
                // group when a site replaces its player element.
                targetMediaContextId = null
                targetPlaybackSessionId = requestedSessionId
                downloadSheetSource = DownloadSheetSource.BROWSER
                showSheet = true
                resolverMessage = null
                val requestSessionId = session.sessionId
                val requestGeneration = session.webViewGeneration
                fun stillOwnsDownloadSheet(): Boolean =
                    viewModel.sessionManager.activeSessionId == requestSessionId &&
                        session.webViewGeneration == requestGeneration &&
                        session.isActive

                scope.launch {
                    if (requestedSessionId != null) {
                        session.candidateStore.activatePlaybackSession(
                            playbackSessionId = requestedSessionId,
                            eventTime = System.currentTimeMillis(),
                        )
                    }
                    val snapshot = if (requestedSessionId != null) {
                        // A per-video button must never borrow another video's URL.
                        session.candidateStore.snapshot(requestedSessionId)
                    } else {
                        session.candidateStore.downloadSnapshot(selectedSessionId)
                    }
                    if (!stillOwnsDownloadSheet()) return@launch

                    DebugLogger.log(
                        "FAB_RESOLVER_INPUT",
                        "sessionId=$requestSessionId | playbackSessionId=$selectedSessionId | candidateCount=${snapshot.size}",
                    )
                    if (snapshot.isEmpty()) {
                        resolving = false
                        resolverMessage = "Bu videoya ait indirilebilir kaynak henüz bulunamadı"
                    } else {
                        resolving = true
                        variants.clear()
                        val resolved = resolver.resolve(
                            candidates = snapshot,
                            capturedSubtitles = session.capturedSubtitles,
                            userAgent = session.webViewInstance?.settings?.userAgentString.orEmpty(),
                            currentMediaTitle = session.webViewInstance?.title
                                ?.trim()
                                ?.takeIf(String::isNotBlank),
                            cookieProvider = { url ->
                                CookieManager.getInstance().getCookie(url)
                            },
                        )
                        if (!stillOwnsDownloadSheet()) return@launch

                        variants.clear()
                        resolved.variants.forEach { variant ->
                            val index = variants.indexOfFirst {
                                it.stableId == variant.stableId
                            }
                            if (index >= 0) variants[index] = variant else variants.add(variant)
                        }
                        resolverMessage = resolved.message
                        if (selectedSubtitleId == null) {
                            selectedSubtitleId = resolved.variants.asSequence()
                                .flatMap { it.subtitles.asSequence() }
                                .firstOrNull(MediaSubtitle::isDefault)
                                ?.stableId
                        }
                        resolving = false
                    }
                }
            }
        }
    }


    DisposableEffect(Unit) {
        DebugLogger.log("LIFECYCLE", "BROWSER_ROUTE_ENTER")
        onDispose {
            DebugLogger.log("LIFECYCLE", "BROWSER_ROUTE_EXIT")
            exitFullscreen()
        }
    }

    DisposableEffect(activeSessionId) {
        onDispose {
            activeSession?.let { viewModel.onDetached(it) }
            val currentWebView = activeSession?.webViewInstance
            (currentWebView?.parent as? android.view.ViewGroup)?.removeView(currentWebView)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                if (activeSession?.pageUrl?.isNotEmpty() == true) {
                    BrowserAddressBar(
                        address = activeSession.address,
                        canGoBack = activeSession.canGoBack,
                        canGoForward = activeSession.canGoForward,
                        tabCount = viewModel.sessionManager.sessions.size,
                        onAddressChange = { activeSession.address = it },
                        onGo = { target ->
                            val normalized = viewModel.normalizeAddress(target)
                            activeSession.lastUserRequestedUrl = normalized
                            activeSession.currentNavigationOrigin = NavigationOrigin.USER
                            activeSession.lastFailure = null
                            if (activeSession.address != normalized) activeSession.address = normalized
                            if (activeSession.pageUrl != normalized) activeSession.pageUrl = normalized
                            activeSession.webViewInstance?.loadUrl(normalized)
                        },
                        onBack = { activeSession.webViewInstance?.goBack() },
                        onForward = { activeSession.webViewInstance?.goForward() },
                        onRefresh = {
                            activeSession.currentNavigationOrigin = NavigationOrigin.RELOAD
                            activeSession.webViewInstance?.reload()
                        },
                        onTabSwitcherClick = { showTabSwitcher = true }
                    )
                }
            },
            floatingActionButton = {
                if (activeSession != null && activeSession.pageUrl.isNotEmpty()) {
                    BrowserFab(
                        sessionId = activeSessionId,
                        candidateStore = activeSession.candidateStore,
                        onClick = { openDownloadSheet(null) }
                    )
                }
            },
        ) { padding ->
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                if (activeSession != null) {
                    if (activeSession.pageUrl.isEmpty()) {
                        HomeScreen(
                            tabCount = viewModel.sessionManager.sessions.size,
                            onTabSwitcherClick = { showTabSwitcher = true },
                            onGo = { target ->
                                val normalized = viewModel.normalizeAddress(target)
                                activeSession.lastUserRequestedUrl = normalized
                                activeSession.currentNavigationOrigin = NavigationOrigin.USER
                                activeSession.lastFailure = null
                                activeSession.address = normalized
                                activeSession.pageUrl = normalized
                                activeSession.webViewInstance?.loadUrl(normalized)
                            },
                            onInstagramClick = {
                                instagramCoordinator.reset()
                                showInstagramLinkSheet = true
                            },
                            onSettingsClick = onSettingsClick,
                            onNewTabClick = {
                                viewModel.sessionManager.createSession()
                            },
                            onDownloadsClick = onDownloadsClick
                        )
                    } else if (activeSession.recoveryState == RendererRecoveryState.USER_ACTION_REQUIRED) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                        ) {
                            Text("Bu sayfanın görüntüleme işlemi beklenmedik şekilde durdu.", style = MaterialTheme.typography.bodyLarge)
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { viewModel.reloadCrashedSession(activeSession) }) {
                                Text("Sayfayı yeniden yükle")
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = { viewModel.sessionManager.closeSession(activeSession.sessionId) }) {
                                Text("Sekmeyi kapat")
                            }
                        }
                    } else {
                        key(activeSessionId, activeSession.webViewGeneration) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                BrowserWebViewContainer(
                                    session = activeSession,
                                    viewModel = viewModel,
                                    injectionScript = injectionScript,
                                    bridgeName = bridgeName,
                                    settings = settings,
                                    siteCompatibilityStore = siteCompatibilityStore,
                                    onPageChangedCb = { url ->
                                        if (activeSession.pageUrl != url) activeSession.pageUrl = url
                                        if (activeSession.address != url) activeSession.address = url
                                    },
                                    onHistoryUpdatedCb = { _, _ ->
                                        val canGoBack = activeSession.webViewInstance?.canGoBack() == true
                                        val canGoForward = activeSession.webViewInstance?.canGoForward() == true
                                        if (activeSession.canGoBack != canGoBack) activeSession.canGoBack = canGoBack
                                        if (activeSession.canGoForward != canGoForward) activeSession.canGoForward = canGoForward
                                    },
                                    onPageResetCb = {
                                        viewModel.viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            activeSession.candidateStore.clear()
                                        }
                                        activeSession.variants.clear()
                                        activeSession.capturedSubtitles.clear()
                                        activeSession.activeVideoSessions.clear()
                                        activeSession.facebookRequestContextRegistry.clear()
                                        activeSession.facebookInlineDashStore.clear()
                                        activeSession.compatibilityProfileOverride = null
                                        activeSession.desktopCompatibilityMode = false
                                        activeSession.desktopFallbackAttempted = false
                                        activeSession.disabledCaptureLayers.clear()
                                        activeSession.lastFailure = null
                                        targetPlaybackSessionId = null
                                        targetMediaContextId = null
                                        selectedSubtitleId = null
                                    },
                                    recordCandidateCb = recordCandidate,
                                    recordSubtitleCb = recordSubtitle,
                                    onDownloadSessionRequestedCb = { playbackSessionId ->
                                        openDownloadSheet(playbackSessionId)
                                    },
                                    onRendererCrashCb = { view, didCrash ->
                                        viewModel.handleRendererCrash(activeSession, view, didCrash)
                                    },
                                    onShowCustomView = { view, callback ->
                                        fullscreenCallback?.onCustomViewHidden()
                                        showSheet = false
                                        fullScreenView = view
                                        fullscreenCallback = callback
                                    },
                                    onHideCustomView = {
                                        fullScreenView = null
                                        fullscreenCallback = null
                                    },
                                    onFacebookVideoDownloadRequestedCb = { request ->
                                        val requestSessionId = activeSession.sessionId
                                        val requestGeneration = activeSession.webViewGeneration
                                        viewModel.viewModelScope.launch {
                                            if (
                                                activeSession.webViewGeneration != requestGeneration ||
                                                !activeSession.isActive ||
                                                viewModel.sessionManager.activeSessionId != requestSessionId
                                            ) return@launch
                                            targetPlaybackSessionId = null
                                            targetMediaContextId = request.contextId
                                            resolverMessage = null
                                            resolving = true
                                            downloadSheetSource = DownloadSheetSource.BROWSER
                                            variants.clear()
                                            showSheet = true
                                            val coordinator = FacebookVideoDownloadCoordinator(
                                                candidateStore = activeSession.candidateStore,
                                                inlineDashStore = activeSession.facebookInlineDashStore,
                                                resolver = resolver,
                                            )

                                            suspend fun resolveOnce(): FacebookVideoDownloadCoordinator.Result =
                                                coordinator.resolve(
                                                    request = request,
                                                    capturedSubtitles = activeSession.capturedSubtitles,
                                                    userAgent = activeSession.webViewInstance
                                                        ?.settings
                                                        ?.userAgentString
                                                        .orEmpty(),
                                                    currentMediaTitle = activeSession.webViewInstance
                                                        ?.title
                                                        ?.trim()
                                                        ?.takeIf(String::isNotBlank),
                                                    cookieProvider = { url ->
                                                        CookieManager.getInstance().getCookie(url)
                                                    },
                                                )

                                            var result = resolveOnce()
                                            if (result == FacebookVideoDownloadCoordinator.Result.NoCandidateYet) {
                                                val now = System.currentTimeMillis()
                                                val capture = FacebookTargetedCapture(
                                                    browserSessionId = activeSession.sessionId,
                                                    mediaContextId = request.contextId,
                                                    platformMediaId = request.platformMediaId,
                                                    postId = request.postId,
                                                    permalink = request.permalink,
                                                    requestGroupId = request.requestGroupId
                                                        ?: "target_${UUID.randomUUID()}",
                                                    startedAt = now,
                                                    expiresAt = now + FACEBOOK_TARGETED_CAPTURE_TTL_MS,
                                                )
                                                activeSession.facebookRequestContextRegistry
                                                    .startTargetedCapture(capture)
                                                activeSession.webViewInstance?.let { webView ->
                                                    webView.post {
                                                        webView.evaluateJavascript(
                                                            "window.__videoCepCaptureFacebookContext && " +
                                                                "window.__videoCepCaptureFacebookContext(" +
                                                                JSONObject.quote(request.contextId) + ");",
                                                            null,
                                                        )
                                                    }
                                                }
                                                try {
                                                    for (
                                                        poll in 1..FACEBOOK_TARGETED_CAPTURE_MAX_POLLS
                                                    ) {
                                                        delay(FACEBOOK_TARGETED_CAPTURE_POLL_MS)
                                                        result = resolveOnce()
                                                        if (
                                                            result !=
                                                            FacebookVideoDownloadCoordinator.Result.NoCandidateYet
                                                        ) {
                                                            break
                                                        }
                                                    }
                                                } finally {
                                                    activeSession.facebookRequestContextRegistry
                                                        .clearTargetedCapture(request.contextId)
                                                }
                                            }

                                            val finalResult = result
                                            if (
                                                activeSession.webViewGeneration != requestGeneration ||
                                                !activeSession.isActive ||
                                                viewModel.sessionManager.activeSessionId != requestSessionId
                                            ) {
                                                return@launch
                                            }
                                            when (finalResult) {
                                                is FacebookVideoDownloadCoordinator.Result.Resolved -> {
                                                    variants.clear()
                                                    finalResult.variants
                                                        .filter { it.mediaContextId == request.contextId ||
                                                            (request.platformMediaId != null &&
                                                                it.platformMediaId == request.platformMediaId) ||
                                                            (request.postId != null && it.postId == request.postId)
                                                        }
                                                        .distinctBy(MediaVariant::stableId)
                                                        .forEach(variants::add)
                                                    resolverMessage = finalResult.message
                                                }
                                                FacebookVideoDownloadCoordinator.Result.NoCandidateYet -> {
                                                    resolverMessage =
                                                        "Bu Facebook videosuna ait kaynak henüz bulunamadı. Videoyu oynatıp tekrar deneyin."
                                                }
                                                is FacebookVideoDownloadCoordinator.Result.Failed -> {
                                                    resolverMessage = finalResult.safeMessage
                                                }
                                            }
                                            resolving = false
                                        }
                                    }
                                )
                                BrowserLoadOverlay(
                                    session = activeSession,
                                    onRetry = { viewModel.retrySession(activeSession) },
                                    onSafeBaseline = { viewModel.activateSafeBaseline(activeSession) },
                                    onDefaultProfile = { viewModel.useDefaultProfile(activeSession) },
                                    onAdvanceBisect = { viewModel.advanceCompatibilityBisect(activeSession) },
                                    onStopBisect = { viewModel.stopCompatibilityBisect(activeSession) },
                                    onOpenExternally = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(activeSession.pageUrl)),
                                            )
                                        }
                                    },
                                    onBack = {
                                        if (activeSession.webViewInstance?.canGoBack() == true) {
                                            activeSession.webViewInstance?.goBack()
                                        } else {
                                            activeSession.pageUrl = ""
                                            activeSession.address = ""
                                            activeSession.loadState = BrowserLoadState.Idle
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        fullScreenView?.let { customView ->
            key(customView) {
                AndroidView(
                    modifier = Modifier.fillMaxSize().background(Color.Black),
                    factory = { customView },
                )
            }
        }
    }

    if (showSheet && activeSession != null) {
        val instagramSheet = downloadSheetSource == DownloadSheetSource.INSTAGRAM
        BrowserBottomSheet(
            candidateStore = activeSession.candidateStore.takeUnless { instagramSheet },
            variants = if (instagramSheet) instagramVariants else variants,
            capturedSubtitles = if (instagramSheet) emptyList() else capturedSubtitles,
            targetPlaybackSessionId = if (instagramSheet) null else targetPlaybackSessionId,
            targetMediaContextId = if (instagramSheet) null else targetMediaContextId,
            resolving = resolving,
            resolverMessage = resolverMessage,
            selectedSubtitleId = selectedSubtitleId,
            subtitleMenuExpanded = subtitleMenuExpanded,
            onDismiss = {
                showSheet = false
                if (instagramSheet) {
                    instagramVariants.clear()
                    instagramCoordinator.reset()
                    downloadSheetSource = DownloadSheetSource.BROWSER
                }
            },
            onSubtitleMenuExpandedChange = { subtitleMenuExpanded = it },
            onSubtitleSelect = { selectedSubtitleId = it },
            onEnqueue = enqueue,
        )
    }

    if (showInstagramLinkSheet) {
        val submitInstagram: (String) -> Unit = { submittedUrl ->
            val requestGeneration = ++instagramRequestGeneration
            scope.launch {
                targetPlaybackSessionId = null
                targetMediaContextId = null
                resolverMessage = null
                when (val result = instagramCoordinator.resolve(submittedUrl)) {
                    is InstagramCoordinatorResult.Success -> {
                        if (requestGeneration != instagramRequestGeneration) return@launch
                        instagramVariants.clear()
                        result.variants.forEach { variant ->
                            val index = instagramVariants.indexOfFirst {
                                it.stableId == variant.stableId
                            }
                            if (index >= 0) {
                                instagramVariants[index] = variant
                            } else {
                                instagramVariants.add(variant)
                            }
                        }
                        resolverMessage = buildString {
                            append(result.media.title ?: "Instagram videosu")
                            if (result.media.items.size > 1) {
                                append(" • ${result.media.items.size} medya")
                            }
                        }
                        selectedSubtitleId = null
                        downloadSheetSource = DownloadSheetSource.INSTAGRAM
                        showInstagramLinkSheet = false
                        showSheet = true
                    }

                    is InstagramCoordinatorResult.Failure -> {
                        if (requestGeneration != instagramRequestGeneration) return@launch
                        DebugLogger.log(
                            "INSTAGRAM_RESOLUTION_FAILED",
                            "type=${result.error.javaClass.simpleName}",
                        )
                    }
                }
            }
        }

        InstagramLinkSheet(
            value = instagramLinkText,
            state = instagramState,
            onValueChange = {
                instagramLinkText = it
                if (instagramState !is InstagramDownloadState.Idle) {
                    instagramCoordinator.reset()
                }
            },
            onDismiss = {
                instagramRequestGeneration++
                showInstagramLinkSheet = false
                instagramCoordinator.reset()
            },
            onSubmit = submitInstagram,
            onRetry = { submitInstagram(instagramLinkText) },
            onOpenInstagram = {
                instagramRequestGeneration++
                val loginState = instagramState as? InstagramDownloadState.LoginRequired
                val instagramTarget = when (loginState?.reason) {
                    InstagramError.ChallengeRequired,
                    InstagramError.PrivateOrUnauthorized ->
                        loginState.canonicalUrl ?: "https://www.instagram.com/accounts/login/"
                    else -> "https://www.instagram.com/accounts/login/"
                }
                val targetSession = activeSession
                    ?.takeIf { it.pageUrl.isBlank() }
                    ?: viewModel.sessionManager.createSession()
                targetSession?.let { session ->
                    session.lastUserRequestedUrl = instagramTarget
                    session.currentNavigationOrigin = NavigationOrigin.USER
                    session.lastFailure = null
                    session.address = instagramTarget
                    session.pageUrl = instagramTarget
                    session.webViewInstance?.loadUrl(instagramTarget)
                }
                showInstagramLinkSheet = false
                Toast.makeText(
                    context,
                    "Instagram girişini veya doğrulamayı gerçek Instagram sayfasında tamamlayıp bağlantıyı tekrar deneyin",
                    Toast.LENGTH_LONG,
                ).show()
            },
        )
    }

    rightsDialogVariant?.let { downloadVariant ->
        AlertDialog(
            onDismissRequest = { rightsDialogVariant = null },
            title = { Text("İndirme kullanım onayı") },
            text = {
                Text(
                    "Yalnızca size ait olan veya indirme iznine sahip olduğunuz içerikleri indirin. " +
                        "Telif hakkı, hizmet koşulları ve yürürlükteki yasalara uymak sizin sorumluluğunuzdadır.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        settings.rightsConfirmationAccepted = true
                        rightsDialogVariant = null
                        if (downloadVariant.instagramRecipe != null) {
                            instagramCoordinator.markEnqueuing(1)
                        }
                        enqueueWithPermissions(downloadVariant)
                    },
                ) {
                    Text("Onayla ve indir")
                }
            },
            dismissButton = {
                TextButton(onClick = { rightsDialogVariant = null }) {
                    Text("Vazgeç")
                }
            },
        )
    }

    if (showTabSwitcher) {
        ModalBottomSheet(onDismissRequest = { showTabSwitcher = false }) {
            LazyColumn(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                items(viewModel.sessionManager.sessions, key = { it.sessionId }) { session ->
                    val isSelected = session.sessionId == activeSessionId
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                viewModel.sessionManager.selectSession(session.sessionId)
                                showTabSwitcher = false
                            },
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = session.webViewInstance?.title?.takeIf { it.isNotBlank() } ?: session.address.takeIf { it.isNotBlank() } ?: "Yeni Sekme",
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.sessionManager.closeSession(session.sessionId) }) {
                                Icon(Icons.Default.Close, contentDescription = "Kapat")
                            }
                        }
                    }
                }
                item {
                    Button(
                        onClick = {
                            viewModel.sessionManager.createSession()
                            showTabSwitcher = false
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) {
                        Text("Yeni Sekme Aç")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstagramLinkSheet(
    value: String,
    state: InstagramDownloadState,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenInstagram: () -> Unit,
) {
    val context = LocalContext.current
    val resolving = state == InstagramDownloadState.ValidatingUrl ||
        state == InstagramDownloadState.ResolvingPublic ||
        state == InstagramDownloadState.ResolvingWithSession ||
        state is InstagramDownloadState.Enqueuing
    val statusText = when (state) {
        InstagramDownloadState.Idle -> null
        InstagramDownloadState.ValidatingUrl -> "Bağlantı doğrulanıyor…"
        InstagramDownloadState.ResolvingPublic -> "Herkese açık medya bilgileri aranıyor…"
        InstagramDownloadState.ResolvingWithSession -> "Instagram oturumunuzla tekrar deneniyor…"
        is InstagramDownloadState.LoginRequired ->
            state.reason.userMessage() +
                " Giriş ve güvenlik doğrulaması yalnızca gerçek Instagram sayfasında yapılır; uygulama şifrenizi görmez."
        is InstagramDownloadState.MediaFound ->
            "${state.result.variantCount} medya seçeneği bulundu."
        is InstagramDownloadState.Enqueuing -> "${state.itemCount} indirme hazırlanıyor…"
        is InstagramDownloadState.Success -> "${state.downloadIds.size} indirme sıraya alındı."
        is InstagramDownloadState.Error -> state.error.userMessage()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_instagram),
                    contentDescription = null,
                    tint = Color.Unspecified,
                )
                Column {
                    Text("Instagram bağlantısından video bul", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Herkese açık veya erişim izniniz bulunan Reel, gönderi ve video bağlantısını yapıştırın.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = !resolving,
                label = { Text("Instagram bağlantısı") },
                placeholder = { Text("https://www.instagram.com/reel/…") },
                leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (value.isNotBlank() && !resolving) onSubmit(value)
                }),
            )

            if (resolving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            statusText?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state is InstagramDownloadState.Error) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            if (state is InstagramDownloadState.LoginRequired) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenInstagram,
                ) {
                    Text(
                        if (state.reason == InstagramError.ChallengeRequired) {
                            "Instagram’ı aç ve doğrulamayı tamamla"
                        } else {
                            "Instagram’ı aç ve giriş yap"
                        },
                    )
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onRetry,
                ) {
                    Text("Oturum açtıktan sonra tekrar dene")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = !resolving,
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as? ClipboardManager
                            val clipboardText = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                .orEmpty()
                            if (clipboardText.isNotBlank()) onValueChange(clipboardText)
                        },
                    ) {
                        Text("Panodan yapıştır")
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = value.isNotBlank() && !resolving,
                        onClick = { onSubmit(value) },
                    ) {
                        if (resolving) {
                            CircularProgressIndicator(
                                modifier = Modifier.height(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                            Text(
                                if (state is InstagramDownloadState.Error) "Tekrar dene" else "Videoyu bul",
                            )
                        }
                    }
                }
            }
            Text(
                "Özel hesap koruması, güvenlik doğrulaması, CAPTCHA veya erişim kontrolleri aşılmaz.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

internal fun extractInstagramUrl(value: String?): String? {
    val raw = value?.trim().orEmpty()
    if (raw.isBlank()) return null
    val match = INSTAGRAM_URL.find(raw)
        ?.value
        ?.trimEnd('.', ',', ';', ')', ']', '}')
        ?: return null
    val uri = runCatching { URI(match) }.getOrNull() ?: return null
    val host = uri.host?.lowercase().orEmpty()
    if (
        host != "instagram.com" &&
        host != "www.instagram.com" &&
        host != "m.instagram.com" &&
        host != "l.instagram.com" &&
        host != "instagr.am" &&
        host != "www.instagr.am"
    ) {
        return null
    }
    if (host == "l.instagram.com" || host.endsWith("instagr.am")) return match
    val path = uri.path.orEmpty().lowercase()
    if (
        !path.startsWith("/p/") &&
        !path.startsWith("/reel/") &&
        !path.startsWith("/reels/") &&
        !path.startsWith("/tv/") &&
        !path.startsWith("/stories/") &&
        !path.startsWith("/share/")
    ) {
        return null
    }
    return match
}

private val INSTAGRAM_URL =
    Regex("""https?://(?:www[.]|m[.]|l[.])?(?:instagram[.]com|instagr[.]am)/[^\s<>"']+""", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserAddressBar(
    address: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabCount: Int,
    onAddressChange: (String) -> Unit,
    onGo: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onRefresh: () -> Unit,
    onTabSwitcherClick: () -> Unit
) {
    RecompositionTracker("BROWSER_PERF_ADDRESS_BAR_SUMMARY")
    OutlinedTextField(
        value = address,
        onValueChange = onAddressChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        placeholder = { Text(stringResource(R.string.address_hint)) },
        singleLine = true,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        leadingIcon = {
            IconButton(onClick = onBack, enabled = canGoBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onTabSwitcherClick) {
                    BadgedBox(
                        badge = {
                            if (tabCount > 0) {
                                Badge { Text(tabCount.toString()) }
                            }
                        }
                    ) {
                        Icon(Icons.Default.FilterNone, contentDescription = "Sekmeler")
                    }
                }
                IconButton(onClick = onForward, enabled = canGoForward) {
                    Icon(Icons.Default.ArrowForward, contentDescription = stringResource(R.string.forward))
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.reload))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo(address) }),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
        )
    )
}

@Composable
fun BrowserFab(
    sessionId: String?,
    candidateStore: CandidateStore,
    onClick: () -> Unit
) {
    val candidateCount by candidateStore.candidateCount.collectAsState()
    
    androidx.compose.runtime.LaunchedEffect(sessionId, candidateStore) {
        DebugLogger.log("FAB_SESSION_BIND", "activeSessionId: $sessionId | candidateStore identity: ${System.identityHashCode(candidateStore)} | candidateCount: ${candidateStore.candidateCount.value}")
    }
    
    var previousCount by remember(sessionId) { mutableStateOf(candidateCount) }
    androidx.compose.runtime.LaunchedEffect(sessionId, candidateCount) {
        if (previousCount != candidateCount) {
            DebugLogger.log("FAB_CANDIDATE_COUNT_CHANGED", "sessionId: $sessionId | previousCount: $previousCount | newCount: $candidateCount")
            previousCount = candidateCount
        }
    }
    
    RecompositionTracker("BROWSER_PERF_FAB_SUMMARY")
    FloatingActionButton(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        onClick = {
            DebugLogger.log("FAB_CLICK", "activeSessionId: $sessionId | candidateCount: $candidateCount | candidateStore identity: ${System.identityHashCode(candidateStore)}")
            onClick()
        },
    ) {
        BadgedBox(
            badge = {
                if (candidateCount > 0) {
                    Badge { Text(candidateCount.coerceAtMost(99).toString()) }
                }
            },
        ) {
            Icon(Icons.Default.Download, contentDescription = stringResource(R.string.download))
        }
    }
}

@Composable
private fun BoxScope.BrowserLoadOverlay(
    session: BrowserSession,
    onRetry: () -> Unit,
    onSafeBaseline: () -> Unit,
    onDefaultProfile: () -> Unit,
    onAdvanceBisect: () -> Unit,
    onStopBisect: () -> Unit,
    onOpenExternally: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    when (val state = session.loadState) {
        is BrowserLoadState.Loading -> {
            LinearProgressIndicator(
                progress = { state.progress.coerceIn(0, 100) / 100f },
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            )
        }
        is BrowserLoadState.WaitingForVisualCommit -> {
            LinearProgressIndicator(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            )
        }
        is BrowserLoadState.Recovering -> {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = "Sayfa güvenli şekilde kurtarılıyor: ${state.step.name}",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        is BrowserLoadState.Failed -> {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Sayfa açılamadı",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = state.failure.userMessage(),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    when (val failure = state.failure) {
                        is BrowserFailure.WebViewUnavailable -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "WebView sağlayıcısı: ${failure.providerPackage ?: "bulunamadı"}" +
                                    (failure.providerVersion?.let { " • $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        is BrowserFailure.WebViewInitializationFailed -> {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "WebView sağlayıcısı: ${failure.providerPackage ?: "bilinmiyor"}" +
                                    (failure.providerVersion?.let { " • $it" } ?: "") +
                                    " • ${failure.errorType}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        else -> Unit
                    }
                    val host = runCatching { URI(state.url).host }.getOrNull()
                    if (!host.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(host, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                        Text("Yeniden dene")
                    }
                    Spacer(Modifier.height(8.dp))
                    if (session.compatibilityProfileOverride != ProfileType.SAFE_BASELINE) {
                        OutlinedButton(
                            onClick = onSafeBaseline,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Güvenli tarayıcı modunda dene")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onDefaultProfile,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Normal tarayıcı moduna dön")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                            Text("Geri dön")
                        }
                        TextButton(onClick = onOpenExternally, modifier = Modifier.weight(1f)) {
                            Text("Harici tarayıcı")
                        }
                    }
                    TextButton(
                        onClick = {
                            val profile = com.sirketadi.videocep.browser.engine.BrowserWebViewHost
                                .effectiveProfile(context, session)
                            val report = BrowserDiagnostics.toSafeJson(
                                BrowserDiagnostics.snapshot(session, profile),
                            )
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(
                                android.content.ClipData.newPlainText(
                                    "VideoCep tarayıcı tanılama",
                                    report,
                                ),
                            )
                            Toast.makeText(
                                context,
                                "Gizli veriler çıkarılarak teknik bilgi kopyalandı.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    ) {
                        Text("Teknik bilgiyi kopyala")
                    }
                }
            }
        }
        is BrowserLoadState.Interactive -> {
            val stepIndex = session.compatibilityBisectStep
            val step = stepIndex?.let { index ->
                BrowserLayerBisectController.steps.firstOrNull { it.index == index }
            }
            if (step != null) {
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Uyumluluk testi ${step.index}/6: ${step.name}",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (BrowserLayerBisectController.next(step.index) != null) {
                            TextButton(onClick = onAdvanceBisect) { Text("Sonraki katman") }
                        }
                        TextButton(onClick = onStopBisect) { Text("Bitir") }
                    }
                }
            }
        }
        BrowserLoadState.Idle -> Unit
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserWebViewContainer(
    session: BrowserSession,
    viewModel: BrowserViewModel,
    injectionScript: String,
    bridgeName: String,
    settings: AppSettings,
    siteCompatibilityStore: SiteCompatibilityStore,
    onPageChangedCb: (String) -> Unit,
    onHistoryUpdatedCb: (String, Boolean) -> Unit,
    onPageResetCb: () -> Unit,
    recordCandidateCb: (MediaCandidate) -> Unit,
    recordSubtitleCb: (MediaSubtitle) -> Unit,
    onDownloadSessionRequestedCb: (String?) -> Unit,
    onRendererCrashCb: (WebView, Boolean) -> Unit,
    onShowCustomView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onHideCustomView: () -> Unit,
    onFacebookVideoDownloadRequestedCb: (FacebookFabRequest) -> Unit = {},
) {
    RecompositionTracker("BROWSER_PERF_WEBVIEW_CONTAINER_SUMMARY")

    var pendingFilePathCallback by remember { mutableStateOf<android.webkit.ValueCallback<Array<android.net.Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingFilePathCallback?.onReceiveValue(uris.toTypedArray())
        } else {
            pendingFilePathCallback?.onReceiveValue(null)
        }
        pendingFilePathCallback = null
    }

    var pendingPermissionRequest by remember { mutableStateOf<android.webkit.PermissionRequest?>(null) }
    val permissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grantedMap ->
        val request = pendingPermissionRequest
        if (request != null) {
            val grantedResources = mutableListOf<String>()
            if (grantedMap[Manifest.permission.CAMERA] == true && request.resources.contains(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                grantedResources.add(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)
            }
            if (grantedMap[Manifest.permission.RECORD_AUDIO] == true && request.resources.contains(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                grantedResources.add(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE)
            }
            if (grantedResources.isNotEmpty()) {
                request.grant(grantedResources.toTypedArray())
            } else {
                request.deny()
            }
            pendingPermissionRequest = null
        }
    }

    var pendingGeolocationRequest by remember { mutableStateOf<Pair<String, android.webkit.GeolocationPermissions.Callback>?>(null) }
    val geolocationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grantedMap ->
        val request = pendingGeolocationRequest
        if (request != null) {
            val granted = grantedMap[Manifest.permission.ACCESS_FINE_LOCATION] == true || grantedMap[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            request.second.invoke(request.first, granted, false)
            pendingGeolocationRequest = null
        }
    }

    DisposableEffect(session.sessionId, session.webViewGeneration) {
        onDispose {
            // A permission/file callback belongs to the current WebView generation.
            // Leaving it pending after a tab switch or hard recovery can keep the
            // website blocked forever and may deliver a result to a destroyed view.
            pendingFilePathCallback?.onReceiveValue(null)
            pendingFilePathCallback = null
            pendingPermissionRequest?.deny()
            pendingPermissionRequest = null
            pendingGeolocationRequest?.let { (origin, callback) ->
                callback.invoke(origin, false, false)
            }
            pendingGeolocationRequest = null
        }
    }

    if (pendingPermissionRequest != null) {
        val request = pendingPermissionRequest!!
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                request.deny()
                pendingPermissionRequest = null
            },
            title = { Text("İzin İsteği") },
            text = { Text("Site kamera veya mikrofon izni istiyor. Onaylıyor musunuz?") },
            confirmButton = {
                Button(onClick = {
                    val androidPerms = mutableListOf<String>()
                    if (request.resources.contains(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                        androidPerms.add(Manifest.permission.CAMERA)
                    }
                    if (request.resources.contains(android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                        androidPerms.add(Manifest.permission.RECORD_AUDIO)
                    }
                    if (androidPerms.isNotEmpty()) {
                        permissionsLauncher.launch(androidPerms.toTypedArray())
                    } else {
                        request.deny()
                        pendingPermissionRequest = null
                    }
                }) { Text("İzin Ver") }
            },
            dismissButton = {
                Button(onClick = {
                    request.deny()
                    pendingPermissionRequest = null
                }) { Text("Reddet") }
            }
        )
    }

    if (pendingGeolocationRequest != null) {
        val request = pendingGeolocationRequest!!
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                request.second.invoke(request.first, false, false)
                pendingGeolocationRequest = null
            },
            title = { Text("Konum İzni İsteği") },
            text = { Text("Site konum izni istiyor. Onaylıyor musunuz?") },
            confirmButton = {
                Button(onClick = {
                    geolocationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text("İzin Ver") }
            },
            dismissButton = {
                Button(onClick = {
                    request.second.invoke(request.first, false, false)
                    pendingGeolocationRequest = null
                }) { Text("Reddet") }
            }
        )
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { activityContext ->
            RecompositionLogger.log("BROWSER_ANDROIDVIEW_FACTORY")
            val factoryGeneration = session.webViewGeneration
            val holder = FrameLayout(activityContext)

            val chromeClient = MediaWebChromeClient(
                context = activityContext,
                showCustomView = onShowCustomView,
                hideCustomView = onHideCustomView,
                openUserWindow = { targetUrl ->
                    viewModel.sessionManager.createSession(targetUrl)
                },
                onProgressChangedCb = { _, newProgress ->
                    session.loadProgress = newProgress.coerceIn(0, 100)
                    val current = session.loadState
                    if (current !is BrowserLoadState.Failed && newProgress < 100) {
                        session.loadState = BrowserLoadState.Loading(
                            progress = newProgress,
                            url = session.pageUrl,
                            startedAt = (current as? BrowserLoadState.Loading)?.startedAt
                                ?: System.currentTimeMillis(),
                        )
                    }
                },
                onShowFileChooserCb = { callback, _ ->
                    pendingFilePathCallback?.onReceiveValue(null)
                    pendingFilePathCallback = callback
                    fileChooserLauncher.launch("*/*")
                    true
                },
                onPermissionRequestedCb = { request ->
                    pendingPermissionRequest?.deny()
                    pendingPermissionRequest = request
                },
                onGeolocationPermissionsShowPromptCb = { origin, callback ->
                    pendingGeolocationRequest?.let { (oldOrigin, oldCallback) ->
                        oldCallback.invoke(oldOrigin, false, false)
                    }
                    pendingGeolocationRequest = origin to callback
                },
                onReceivedTitleCb = { title ->
                    session.pageTitle = title
                },
                onReceivedIconCb = { icon ->
                    session.favicon = icon
                }
            )

            val javascriptInterface = MediaJavascriptBridge(
                pageUrlProvider = { session.webViewInstance?.url.orEmpty() },
                onCandidate = { candidate ->
                    session.webViewInstance?.post { recordCandidateCb(candidate) }
                },
                onSubtitle = { subtitle ->
                    session.webViewInstance?.post { recordSubtitleCb(subtitle) }
                },
                onActiveSession = { activeVideoSession ->
                    session.webViewInstance?.post { 
                        if (session.webViewGeneration == factoryGeneration) {
                            session.activeVideoSessions[activeVideoSession.playbackSessionId] = activeVideoSession
                            if (
                                activeVideoSession.event == "play" ||
                                activeVideoSession.event == "playing"
                            ) {
                                viewModel.viewModelScope.launch {
                                    session.candidateStore.activatePlaybackSession(
                                        activeVideoSession.playbackSessionId,
                                        activeVideoSession.time,
                                    )
                                }
                            }
                        } else {
                            DebugLogger.log("RENDERER_STALE_CALLBACK_IGNORED", "sessionId=${session.sessionId} | callbackGeneration=$factoryGeneration")
                        }
                    }
                },
                onDownloadSessionRequested = { playbackSessionId ->
                    session.webViewInstance?.post {
                        if (
                            session.webViewGeneration == factoryGeneration &&
                            session.isActive &&
                            viewModel.sessionManager.activeSessionId == session.sessionId
                        ) {
                            onDownloadSessionRequestedCb(playbackSessionId)
                        } else {
                            DebugLogger.log(
                                "INACTIVE_SESSION_DOWNLOAD_REQUEST_IGNORED",
                                "sessionId=${session.sessionId}",
                            )
                        }
                    }
                },
                onFacebookVideoDownloadRequested = { request ->
                    if (
                        session.webViewGeneration != factoryGeneration ||
                        !session.isActive ||
                        viewModel.sessionManager.activeSessionId != session.sessionId
                    ) {
                        DebugLogger.log(
                            "FACEBOOK_STALE_FAB_REQUEST",
                            "sessionId=${session.sessionId}",
                        )
                    } else {
                        onFacebookVideoDownloadRequestedCb(request)
                    }
                },
                onFacebookDashManifest = { payload ->
                    if (session.webViewGeneration == factoryGeneration) {
                        session.facebookInlineDashStore.put(payload)
                        session.facebookRequestContextRegistry.registerContext(
                            mediaUrl = null,
                            mediaContextId = payload.mediaContextId,
                            platformMediaId = payload.platformMediaId,
                            postId = payload.postId,
                            permalink = payload.permalink,
                            requestGroupId = payload.requestGroupId,
                        )
                    }
                },
            )

            val client = MediaWebViewClient(
                delegate = object : BrowserClientDelegate {
                    override val sessionId: String = session.sessionId
                    override val injectionScript: String = injectionScript
                    override val bridgeName: String = bridgeName
                    override val userAgent: String
                        get() = session.webViewInstance
                            ?.settings
                            ?.userAgentString
                            ?.takeIf(String::isNotBlank)
                            ?: WebSettings.getDefaultUserAgent(activityContext)
                    override val requestContextStore: SiteRequestContextStore = session.requestContextStore
                    override val facebookRequestContextRegistry: FacebookRequestContextRegistry =
                        session.facebookRequestContextRegistry
                    override val isActive: Boolean
                        get() = session.isActive

                    override fun currentProfile(): BrowserCompatibilityProfile =
                        com.sirketadi.videocep.browser.engine.BrowserWebViewHost
                            .effectiveProfile(activityContext, session)

                    override fun captureLayerEnabled(layer: BrowserCaptureLayer): Boolean =
                        currentProfile().allows(layer) &&
                            layer !in session.disabledCaptureLayers

                    override fun adBlockingEnabled(): Boolean {
                        val profile = currentProfile()
                        return settings.adBlocking && profile.adblockMode == "enabled"
                    }
                    override fun desktopFallbackAllowed(): Boolean = !session.desktopFallbackAttempted
                    override fun desktopFallbackUrl(): String = session.lastUserRequestedUrl.ifBlank { session.pageUrl }

                    override fun onDesktopFallback(view: WebView, fallbackUrl: String, reason: String) {
                        viewModel.activateDesktopCompatibilityFallback(
                            session = session,
                            view = view,
                            fallbackUrl = fallbackUrl,
                            reason = reason,
                        )
                    }
                    override fun onNavigationStarted(url: String) {
                        session.navigationSequence++
                        session.currentNavigationId = session.navigationSequence
                        if (session.currentNavigationOrigin == NavigationOrigin.USER) {
                            session.desktopFallbackAttempted = false
                        }
                        session.pageUrl = url
                        viewModel.applyProfileForNavigation(session, url)
                        viewModel.getBlankRecoveryMachine(session)
                            .onNavigationChanged(url)
                        if (session.currentNavigationOrigin != NavigationOrigin.RESTORE) {
                            session.currentNavigationOrigin = NavigationOrigin.REDIRECT
                        }
                    }
                    override fun onPageChanged(url: String) {
                        onPageChangedCb(url)
                    }
                    override fun onPageReset() {
                        onPageResetCb()
                    }
                    override fun onCandidate(candidate: MediaCandidate) {
                        recordCandidateCb(candidate)
                    }
                    override fun onSubtitle(subtitle: MediaSubtitle) {
                        recordSubtitleCb(subtitle)
                    }
                    override fun onHistoryUpdated(url: String, isReload: Boolean) {
                        onHistoryUpdatedCb(url, isReload)
                    }
                    override fun onRendererCrash(view: WebView, didCrash: Boolean) {
                        onRendererCrashCb(view, didCrash)
                    }
                    override fun onLoadStateChanged(state: BrowserLoadState) {
                        if (session.webViewGeneration != factoryGeneration) return
                        if (
                            session.lastFailure != null &&
                            session.loadState is BrowserLoadState.Failed &&
                            state !is BrowserLoadState.Loading
                        ) {
                            return
                        }
                        session.loadState = state
                        if (state is BrowserLoadState.Loading) {
                            session.lastFailure = null
                        }
                    }
                    override fun onMainFrameFailure(url: String, failure: BrowserFailure) {
                        if (session.webViewGeneration != factoryGeneration) return
                        session.lastFailure = failure
                        session.loadState = BrowserLoadState.Failed(url, failure)
                        siteCompatibilityStore.recordFailure(url, failure)
                    }
                    override fun onVisualReady(url: String) {
                        if (session.webViewGeneration != factoryGeneration) return
                        session.lastFailure = null
                        val bisectStep = session.compatibilityBisectStep?.let { index ->
                            BrowserLayerBisectController.steps.firstOrNull { it.index == index }
                        }
                        siteCompatibilityStore.recordSuccess(
                            url = url,
                            profileType = currentProfile().type,
                            disabledLayers = session.disabledCaptureLayers,
                            enabledLayersOverride = bisectStep?.enabledLayers,
                            adblockEnabledOverride = bisectStep?.adBlockEnabled,
                            blankRecoveryEnabledOverride = bisectStep?.blankRecoveryEnabled,
                        )
                    }
                    override fun onProbeCountChanged(count: Int) {
                        session.responseProbeCount = count
                    }
                    override fun onBlockedResource() {
                        session.blockedResourceCount++
                    }
                }
            )

            val instance = try {
                com.sirketadi.videocep.browser.engine.BrowserWebViewHost.getOrCreateAndConfigureWebView(
                    activityContext = activityContext,
                    session = session,
                    chromeClient = chromeClient,
                    client = client,
                    bridgeName = bridgeName,
                    javascriptInterface = javascriptInterface,
                )
            } catch (error: com.sirketadi.videocep.browser.engine.WebViewInitializationException) {
                val failure = error.failure
                val browserFailure = if (failure.provider.packageName.isNullOrBlank()) {
                    BrowserFailure.WebViewUnavailable(
                        providerPackage = failure.provider.packageName,
                        providerVersion = failure.provider.versionName,
                    )
                } else {
                    BrowserFailure.WebViewInitializationFailed(
                        providerPackage = failure.provider.packageName,
                        providerVersion = failure.provider.versionName,
                        errorType = failure.errorType,
                    )
                }
                session.webViewInstance = null
                session.lastFailure = browserFailure
                session.loadState = BrowserLoadState.Failed(
                    url = session.pageUrl,
                    failure = browserFailure,
                )
                DebugLogger.log(
                    "WEBVIEW_VISIBLE_CREATION_FAILED",
                    "sessionId=${session.sessionId} | generation=$factoryGeneration | " +
                        "provider=${failure.provider.packageName.orEmpty()} | " +
                        "version=${failure.provider.versionName.orEmpty()} | type=${failure.errorType}",
                )
                null
            } catch (error: Throwable) {
                if (error is ThreadDeath || error is VirtualMachineError) throw error
                session.webViewInstance = null
                val browserFailure = BrowserFailure.WebViewInitializationFailed(
                    providerPackage = null,
                    providerVersion = null,
                    errorType = error.javaClass.simpleName,
                )
                session.lastFailure = browserFailure
                session.loadState = BrowserLoadState.Failed(session.pageUrl, browserFailure)
                DebugLogger.log(
                    "WEBVIEW_VISIBLE_CONFIGURATION_FAILED",
                    "sessionId=${session.sessionId} | generation=$factoryGeneration | type=${error.javaClass.name}",
                )
                null
            }

            if (instance != null) {
                (instance.parent as? android.view.ViewGroup)?.removeView(instance)
                holder.addView(
                    instance,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
                viewModel.onAttached(session)
            }
            holder
        },
        update = { holder ->
            val instance = session.webViewInstance
            if (instance != null && instance.parent !== holder) {
                (instance.parent as? android.view.ViewGroup)?.removeView(instance)
                holder.removeAllViews()
                holder.addView(
                    instance,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserBottomSheet(
    candidateStore: CandidateStore?,
    variants: List<MediaVariant>,
    capturedSubtitles: List<MediaSubtitle>,
    targetPlaybackSessionId: String?,
    targetMediaContextId: String?,
    resolving: Boolean,
    resolverMessage: String?,
    selectedSubtitleId: String?,
    subtitleMenuExpanded: Boolean,
    onDismiss: () -> Unit,
    onSubtitleMenuExpandedChange: (Boolean) -> Unit,
    onSubtitleSelect: (String?) -> Unit,
    onEnqueue: (MediaVariant) -> Unit
) {
    val candidateFlow = remember(candidateStore) {
        candidateStore?.candidatesFlow
            ?: kotlinx.coroutines.flow.MutableStateFlow<List<MediaCandidate>>(emptyList())
    }
    val candidates by candidateFlow.collectAsState()
    RecompositionTracker("BROWSER_PERF_BOTTOM_SHEET_SUMMARY")
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.media_found), style = MaterialTheme.typography.titleLarge)
            
            val relevantCandidates = when {
                targetMediaContextId != null -> candidates.filter {
                    it.mediaContextId == targetMediaContextId
                }
                targetPlaybackSessionId != null -> candidates.filter {
                    it.playbackSessionId == targetPlaybackSessionId
                }
                else -> candidates.filter(CandidateStore::isStandaloneVisible)
            }
            val visibleVariants = variants.filter { variant ->
                when {
                    targetMediaContextId != null ->
                        variant.mediaContextId == targetMediaContextId
                    targetPlaybackSessionId != null ->
                        variant.playbackSessionId == targetPlaybackSessionId
                    else -> true
                }
            }

            when {
                resolving -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.padding(8.dp))
                        Text(stringResource(R.string.resolving))
                    }
                }
                visibleVariants.isEmpty() -> Text(
                    resolverMessage ?: if (relevantCandidates.isEmpty()) {
                        stringResource(R.string.no_media)
                    } else {
                        stringResource(R.string.unsupported_media)
                    },
                )
                else -> {
                    resolverMessage?.takeIf(String::isNotBlank)?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (visibleVariants.any { it.instagramRecipe != null } &&
                        visibleVariants.mapNotNull { it.instagramRecipe?.mediaIndex }.distinct().size > 1
                    ) {
                        Text(
                            text = "Carousel içindeki her medya öğesi için istediğiniz kaliteyi ayrı ayrı indirebilirsiniz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val availableSubtitles = (
                        visibleVariants.flatMap(MediaVariant::subtitles) + capturedSubtitles
                    )
                        .distinctBy(MediaSubtitle::stableId)
                    if (availableSubtitles.isNotEmpty()) {
                        Box {
                            OutlinedButton(onClick = { onSubtitleMenuExpandedChange(true) }) {
                                val selectedLabel = availableSubtitles.firstOrNull {
                                    it.stableId == selectedSubtitleId
                                }?.label ?: stringResource(R.string.subtitle_none)
                                Text(stringResource(R.string.subtitle_selection, selectedLabel))
                            }
                            DropdownMenu(
                                expanded = subtitleMenuExpanded,
                                onDismissRequest = { onSubtitleMenuExpandedChange(false) },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.subtitle_none)) },
                                    onClick = {
                                        onSubtitleSelect(null)
                                        onSubtitleMenuExpandedChange(false)
                                    },
                                )
                                availableSubtitles.forEach { subtitle ->
                                    DropdownMenuItem(
                                        text = { Text(subtitle.label) },
                                        onClick = {
                                            onSubtitleSelect(subtitle.stableId)
                                            onSubtitleMenuExpandedChange(false)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(visibleVariants, key = MediaVariant::stableId) { variant ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                                colors = androidx.compose.material3.CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = variant.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val resolutionText = when {
                                            variant.height != null -> "${variant.height}p"
                                            variant.width != null -> "${variant.width}p"
                                            else -> null
                                        }
                                        
                                        if (resolutionText != null) {
                                            androidx.compose.material3.Surface(
                                                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                            ) {
                                                Text(
                                                    text = resolutionText,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        } else {
                                            androidx.compose.material3.Surface(
                                                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                            ) {
                                                Text(
                                                    text = "Otomatik",
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }

                                        if (variant.bandwidth != null && variant.bandwidth > 0) {
                                            val bandwidthLabel = if (
                                                variant.capability?.estimatedSizeKnown == true
                                            ) {
                                                String.format(
                                                    java.util.Locale.US,
                                                    "%.1f MB",
                                                    variant.bandwidth / 1048576f,
                                                )
                                            } else if (variant.bandwidth >= 1_000_000L) {
                                                String.format(
                                                    java.util.Locale.US,
                                                    "%.1f Mbps",
                                                    variant.bandwidth / 1_000_000f,
                                                )
                                            } else {
                                                "${variant.bandwidth / 1_000L} kbps"
                                            }
                                            androidx.compose.material3.Surface(
                                                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                            ) {
                                                Text(
                                                    text = bandwidthLabel,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                                )
                                            }
                                        }

                                        androidx.compose.material3.Surface(
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                        ) {
                                            Text(
                                                text = variant.kind.name + (variant.mimeType?.let { " · " + it } ?: ""),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                        Button(
                                            onClick = { onEnqueue(variant) },
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Download,
                                                contentDescription = null,
                                                modifier = Modifier.padding(end = 8.dp)
                                            )
                                            Text(stringResource(R.string.download))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
