package com.sirketadi.videocep.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.dash.offline.DashDownloader
import androidx.media3.exoplayer.hls.offline.HlsDownloader
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExoPlayerAssetLoader
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.sirketadi.videocep.MainActivity
import com.sirketadi.videocep.R
import com.sirketadi.videocep.browser.MediaKind
import com.sirketadi.videocep.browser.MediaHttpClientFactory
import com.sirketadi.videocep.browser.MediaRequestHeaders
import com.sirketadi.videocep.browser.MediaSubtitle
import com.sirketadi.videocep.browser.instagram.InstagramDownloadRefreshResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class VideoDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    private val sessionStore = SessionHeaderStore(appContext)
    private val downloadStore = DownloadStore(appContext)
    private val httpClient = MediaHttpClientFactory.create()
    private val instagramRefreshResolver = InstagramDownloadRefreshResolver(appContext)

    private var lastNotificationTime = 0L
    private var lastNotificationProgress = -2
    private var lastNotificationSubState: String? = null

    @UnstableApi
    override suspend fun doWork(): Result {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: id.toString()
        DownloadExecutionCoordinator.started(downloadId)
        return try {
            val kind = downloadStore.get(downloadId)?.mediaKind
            DownloadExecutionCoordinator.withDownloadPermit(
                downloadId = downloadId,
                mediaKind = kind,
                getMaxSlots = { com.sirketadi.videocep.settings.AppSettings(applicationContext).concurrentDownloads }
            ) {
                executeDownload(downloadId)
            }
        } finally {
            DownloadExecutionCoordinator.finished(downloadId)
        }
    }

    @UnstableApi
    private suspend fun executeDownload(
        downloadId: String,
        allowInstagramRefresh: Boolean = true,
    ): Result {
        val record = downloadStore.get(downloadId) ?: return Result.failure()
        val generation = inputData.getLong(KEY_GENERATION, record.generation)
        if (record.generation != generation) return Result.failure()
        val session = sessionStore.get(downloadId)
        val url = session?.url.orEmpty()
        if (url.isBlank()) {
            if (allowInstagramRefresh && refreshInstagramSource(downloadId, record.mediaKind, session)) {
                return executeDownload(downloadId, allowInstagramRefresh = false)
            }
            markWaitingForSession(downloadId, generation, "Kaynak sayfada videoyu yeniden oynatın")
            return Result.failure(errorData("İndirme bağlantısının süresi doldu"))
        }
        val fileName = record.fileName
        val mimeType = record.mimeType ?: outputMimeType(fileName)
        val kind = record.mediaKind
        val headers = MediaRequestHeaders.forDownload(
            MediaRequestHeaders.refreshTargetCookie(
                headers = session?.headers.orEmpty(),
                mediaUrl = url,
                sourcePageUrl = session?.sourcePageUrl,
                cookieProvider = { target -> CookieManager.getInstance().getCookie(target) },
            ),
        )
        val audioHeaders = session?.audioUrl?.let { audioUrl ->
            MediaRequestHeaders.forDownload(
                MediaRequestHeaders.refreshTargetCookie(
                    headers = session.audioHeaders.ifEmpty { session.headers },
                    mediaUrl = audioUrl,
                    sourcePageUrl = session.sourcePageUrl,
                    cookieProvider = { target -> CookieManager.getInstance().getCookie(target) },
                ),
            )
        }.orEmpty()

        val cookiePresent = headers.keys.any { it.equals("Cookie", true) }
        val refererPresent = headers.keys.any { it.equals("Referer", true) }
        val originPresent = headers.keys.any { it.equals("Origin", true) }
        val userAgentPresent = headers.keys.any { it.equals("User-Agent", true) }
        
        if (CircuitBreaker.isHostBlocked(url)) {
            com.sirketadi.videocep.browser.DebugLogger.log("CIRCUIT_BREAKER", "Host is blocked, delaying execution for url: $url")
            return Result.retry()
        }
        
        com.sirketadi.videocep.browser.DebugLogger.log(
            "DOWNLOAD_REQUEST_CONTEXT",
            "refererPresent: $refererPresent | originPresent: $originPresent | cookiePresent: $cookiePresent | userAgentPresent: $userAgentPresent | contextRestoredAfterProcessRestart: true"
        )

        com.sirketadi.videocep.browser.DebugLogger.log(
            "WORKER_START",
            "Kind: $kind | Video URL present: ${url.isNotBlank()} | Audio URL present: ${session?.audioUrl?.isNotBlank() ?: false}"
        )
        if (!downloadStore.updateIfGeneration(downloadId, generation) {
                it.copy(state = DownloadState.PREPARING, paused = false)
            }
        ) return Result.failure()
        com.sirketadi.videocep.browser.DebugLogger.log("PERF_NOTIFICATION_UPDATE", "Initial notification for $downloadId")
        setForeground(createForegroundInfo(downloadId, fileName, null))
        lastNotificationTime = android.os.SystemClock.elapsedRealtime()

        val temporary = DownloadEnqueuer.temporaryFile(applicationContext, downloadId)
        val subtitleTemporary = DownloadEnqueuer.subtitleTemporaryFile(applicationContext, downloadId)
        return try {
            downloadStore.updateIfGeneration(downloadId, generation) {
                it.copy(state = DownloadState.DOWNLOADING)
            }
            if (kind == MediaKind.HLS || kind == MediaKind.DASH) {
                try {
                    AdaptiveDownloadCache(applicationContext, downloadId, httpClient).use { cache ->
                        var dataSourceFactory = cache.dataSourceFactory(headers)
                        var downloader: androidx.media3.exoplayer.offline.Downloader? = null

                        try {
                            downloader = downloadAdaptiveSegments(
                                downloadId = downloadId,
                                generation = generation,
                                fileName = fileName,
                                url = url,
                                kind = kind,
                                dataSourceFactory = dataSourceFactory,
                                cache = cache,
                            )
                        } catch (e: Exception) {
                            val is403 = generateSequence<Throwable>(e) { it.cause }.any {
                                it is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException &&
                                    it.responseCode == 403
                            }

                            if (is403 && session?.sourcePageUrl != null) {
                                com.sirketadi.videocep.browser.DebugLogger.log(
                                    "DOWNLOAD_RETRY",
                                    "403 encountered. Retrying adaptive download once with refreshed cookies.",
                                )
                                val refreshedHeaders = MediaRequestHeaders.forDownload(
                                    MediaRequestHeaders.refreshTargetCookie(
                                        headers = session.headers,
                                        mediaUrl = url,
                                        sourcePageUrl = session.sourcePageUrl,
                                        cookieProvider = { target ->
                                            CookieManager.getInstance().getCookie(target)
                                        },
                                    ),
                                )
                                cache.clearManifests()
                                dataSourceFactory = cache.dataSourceFactory(refreshedHeaders)
                                try {
                                    downloader = downloadAdaptiveSegments(
                                        downloadId = downloadId,
                                        generation = generation,
                                        fileName = fileName,
                                        url = url,
                                        kind = kind,
                                        dataSourceFactory = dataSourceFactory,
                                        cache = cache,
                                    )
                                } catch (e2: Exception) {
                                    val is403SecondTime =
                                        generateSequence<Throwable>(e2) { it.cause }.any {
                                            it is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException &&
                                                it.responseCode == 403
                                        }
                                    if (is403SecondTime) {
                                        throw IllegalStateException("SOURCE_SESSION_EXPIRED", e2)
                                    }
                                    throw e2
                                }
                            } else {
                                throw e
                            }
                        }
                        ensureOwned(downloadId, generation)
                        downloadStore.updateIfGeneration(downloadId, generation) {
                            it.copy(state = DownloadState.MERGING)
                        }
                        temporary.delete()
                        exportAdaptive(
                            downloadId,
                            fileName,
                            url,
                            kind,
                            temporary,
                            dataSourceFactory,
                        )
                        downloader?.remove()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (media3Error: Exception) {
                    com.sirketadi.videocep.browser.DebugLogger.log(
                        "NATIVE_FFMPEG_FALLBACK",
                        "Media3 adaptive export failed; native remux is starting. " +
                            "error=${media3Error.javaClass.simpleName}",
                    )
                    ensureOwned(downloadId, generation)
                    downloadStore.updateIfGeneration(downloadId, generation) {
                        it.copy(state = DownloadState.MERGING)
                    }
                    temporary.delete()
                    publishAdaptiveProgress(
                        downloadId,
                        fileName,
                        -1,
                        null,
                        "Native akış birleştiriliyor",
                    )
                    NativeFfmpegEngine.remux(
                        inputUrl = url,
                        headers = headers,
                        output = temporary,
                    )
                }
            } else if (kind == MediaKind.MERGE_REQUIRED) {
                com.sirketadi.videocep.browser.DebugLogger.logEvent(
                    stage = "ENQUEUE",
                    candidateId = downloadId,
                    url = url,
                    mimeType = mimeType,
                    kind = kind,
                    width = null,
                    height = null,
                    bandwidth = null,
                    reason = "Kind: MERGE_REQUIRED, AudioUrl: ${if (session?.audioUrl != null) "PRESENT" else "MISSING"}"
                )
                val audioUrl = session?.audioUrl ?: error("MERGE_REQUIRED rotasında audioUrl bulunamadı")
                downloadStore.updateIfGeneration(downloadId, generation) {
                    it.copy(state = DownloadState.MERGING)
                }
                try {
                    publishAdaptiveProgress(
                        downloadId,
                        fileName,
                        -1,
                        null,
                        "Native ses ve video birleştiriliyor",
                    )
                    NativeFfmpegEngine.merge(
                        videoUrl = url,
                        videoHeaders = headers,
                        audioUrl = audioUrl,
                        audioHeaders = audioHeaders,
                        output = temporary,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (nativeError: Exception) {
                    com.sirketadi.videocep.browser.DebugLogger.log(
                        "MEDIA3_MERGE_FALLBACK",
                        "Native merge failed; Media3 merge is starting. " +
                            "error=${nativeError.javaClass.simpleName}",
                    )
                    temporary.delete()
                    exportMerged(
                        downloadId = downloadId,
                        fileName = fileName,
                        videoUrl = url,
                        audioUrl = audioUrl,
                        videoHeaders = headers,
                        audioHeaders = audioHeaders,
                        output = temporary,
                    )
                }
            } else {
                downloadDirect(downloadId, generation, fileName, url, headers, temporary, mimeType)
            }
            ensureOwned(downloadId, generation)
            downloadStore.updateIfGeneration(downloadId, generation) {
                it.copy(state = DownloadState.VERIFYING_OUTPUT)
            }
            if (!temporary.exists() || !temporary.canRead() || temporary.length() <= 0L) {
                throw IllegalStateException("Dosya doğrulanamadı: 0 byte veya okunamıyor")
            }
            if (mimeType?.startsWith("video/") == true) {
                try {
                    val retriever = android.media.MediaMetadataRetriever()
                    retriever.setDataSource(temporary.absolutePath)
                    retriever.release()
                } catch (e: Exception) {
                    throw IllegalStateException("Dosya doğrulanamadı: Bozuk medya dosyası")
                }
            }
            val outputUri = publishToDownloads(temporary, fileName, mimeType)
            if (!downloadStore.updateIfGeneration(downloadId, generation) {
                    it.copy(
                        paused = false,
                        state = DownloadState.VERIFYING_OUTPUT,
                        outputUri = outputUri.toString(),
                    )
                }
            ) {
                deletePublishedOutput(outputUri)
                return Result.failure()
            }
            var subtitleUri: Uri? = null
            var subtitleMimeType: String? = session?.subtitle?.mimeType
            var subtitleError: String? = null
            session?.subtitle?.let { subtitle ->
                try {
                    subtitleTemporary.delete()
                    val refreshedSubtitle = subtitle.copy(
                        headers = MediaRequestHeaders.forDownload(
                            MediaRequestHeaders.refreshTargetCookie(
                                headers = subtitle.headers,
                                mediaUrl = subtitle.url,
                                sourcePageUrl = session.sourcePageUrl,
                                cookieProvider = { target ->
                                    CookieManager.getInstance().getCookie(target)
                                },
                            ),
                        ),
                    )
                    val downloadedSubtitleMimeType = downloadSubtitle(
                        refreshedSubtitle,
                        subtitleTemporary,
                    )
                    subtitleMimeType = downloadedSubtitleMimeType
                    subtitleUri = publishToDownloads(
                        subtitleTemporary,
                        DownloadEnqueuer.createSubtitleFileName(
                            fileName,
                            refreshedSubtitle.copy(mimeType = downloadedSubtitleMimeType),
                        ),
                        downloadedSubtitleMimeType,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    subtitleTemporary.delete()
                    subtitleError = error.message ?: error.javaClass.simpleName
                }
            }
            ensureOwned(downloadId, generation)
            val completed = downloadStore.updateIfGeneration(downloadId, generation) {
                it.copy(
                    paused = false,
                    state = DownloadState.COMPLETED,
                    outputUri = outputUri.toString(),
                    subtitleMimeType = subtitleMimeType,
                    subtitleUri = subtitleUri?.toString(),
                    subtitleError = subtitleError,
                    errorCode = null,
                    errorMessage = null,
                )
            }
            if (!completed) {
                deletePublishedOutput(outputUri)
                subtitleUri?.let(::deletePublishedOutput)
                return Result.failure(errorData("İndirme kaydı artık bu göreve ait değil"))
            }
            sessionStore.remove(downloadId)
            CircuitBreaker.recordSuccess(url)
            DownloadEnqueuer.workingDirectory(applicationContext, downloadId).deleteRecursively()
            com.sirketadi.videocep.browser.DebugLogger.log("DOWNLOAD_FINISHED", "File path: ${outputUri.toString()}")
            Result.success(
                Data.Builder()
                    .putString(KEY_OUTPUT_URI, outputUri.toString())
                    .putString(KEY_OUTPUT_NAME, fileName)
                    .build(),
            )
        } catch (cancelled: CancellationException) {
            if (kind == MediaKind.HLS || kind == MediaKind.DASH) temporary.delete()
            subtitleTemporary.delete()
            cancelNotification(applicationContext, downloadId)
            throw cancelled
        } catch (expired: ExpiredSessionException) {
            if (kind == MediaKind.HLS || kind == MediaKind.DASH) temporary.delete()
            subtitleTemporary.delete()
            if (allowInstagramRefresh && refreshInstagramSource(downloadId, kind, session)) {
                return executeDownload(downloadId, allowInstagramRefresh = false)
            }
            sessionStore.expire(downloadId)
            markWaitingForSession(downloadId, generation, expired.message ?: "Oturum süresi doldu")
            Result.failure(errorData(expired.message ?: "Oturum süresi doldu"))
        } catch (error: Exception) {
            val isInterrupted = generateSequence<Throwable>(error) { it.cause }.any { 
                it is java.io.InterruptedIOException || it is InterruptedException 
            }
            if (isInterrupted && isStopped) {
                if (kind == MediaKind.HLS || kind == MediaKind.DASH) temporary.delete()
                subtitleTemporary.delete()
                cancelNotification(applicationContext, downloadId)
                throw CancellationException("Worker was stopped due to InterruptedIOException")
            }
            if (kind == MediaKind.HLS || kind == MediaKind.DASH) temporary.delete()
            subtitleTemporary.delete()
            val message = error.message ?: error.cause?.message ?: error.javaClass.simpleName
            val responseCode = httpResponseCode(error)
            val code = classifyError(error)
            
            // Log the error to DebugLogger for debugging
            com.sirketadi.videocep.browser.DebugLogger.logEvent(
                stage = "DOWNLOAD_ERROR",
                candidateId = downloadId,
                url = url,
                mimeType = mimeType,
                kind = kind,
                width = null,
                height = null,
                bandwidth = null,
                reason = "ErrorCode: $code, Error: $message, ResponseCode: $responseCode, Exception: ${error.javaClass.simpleName}"
            )
            if (responseCode == 401 || responseCode == 403 || responseCode == 410) {
                if (allowInstagramRefresh && refreshInstagramSource(downloadId, kind, session)) {
                    return executeDownload(downloadId, allowInstagramRefresh = false)
                }
                sessionStore.expire(downloadId)
                markWaitingForSession(
                    downloadId,
                    generation,
                    "Medya sunucusu HTTP " + responseCode + " döndürdü",
                )
                return Result.failure(errorData(message))
            }
            if (code == DownloadErrorCode.NETWORK) {
                CircuitBreaker.recordFailure(url)
            }
            val retry = (code == DownloadErrorCode.NETWORK && runAttemptCount < MAX_RETRIES) || isInterrupted
            downloadStore.updateIfGeneration(downloadId, generation) {
                val finalState = when {
                    it.state == DownloadState.CANCELLED -> DownloadState.CANCELLED
                    it.paused -> DownloadState.PAUSED
                    retry -> DownloadState.QUEUED
                    else -> DownloadState.FAILED
                }
                it.copy(
                    state = finalState,
                    errorCode = code,
                    errorMessage = message,
                )
            }
            if (retry) Result.retry() else Result.failure(errorData(message))
        }
    }

    private suspend fun refreshInstagramSource(
        downloadId: String,
        expectedKind: MediaKind,
        session: DownloadSession?,
    ): Boolean {
        val recipe = session?.instagramRecipe ?: return false
        val refreshed = runCatching {
            instagramRefreshResolver.refresh(recipe, expectedKind)
        }.getOrNull() ?: return false
        sessionStore.put(
            id = downloadId,
            url = refreshed.url,
            audioUrl = refreshed.audioUrl,
            headers = refreshed.headers,
            audioHeaders = refreshed.audioHeaders,
            subtitle = session.subtitle,
            sourcePageUrl = refreshed.pageUrl.ifBlank { session.sourcePageUrl },
            qualityHeight = refreshed.height ?: session.qualityHeight,
            qualityBandwidth = refreshed.bandwidth ?: session.qualityBandwidth,
            instagramRecipe = refreshed.instagramRecipe ?: recipe,
        )
        com.sirketadi.videocep.browser.DebugLogger.log(
            "INSTAGRAM_SOURCE_REFRESHED",
            "downloadId=$downloadId | kind=${refreshed.kind} | mediaIndex=${recipe.mediaIndex}",
        )
        return true
    }

    private fun ensureOwned(downloadId: String, generation: Long) {
        check(downloadStore.get(downloadId)?.generation == generation) {
            "İndirme görevi artık geçerli değil"
        }
    }

    private fun markWaitingForSession(downloadId: String, generation: Long, message: String) {
        downloadStore.updateIfGeneration(downloadId, generation) {
            it.copy(
                state = DownloadState.FETCHING_METADATA,
                errorCode = DownloadErrorCode.EXPIRED_SESSION,
                errorMessage = message,
            )
        }
        val sourcePage = sessionStore.get(downloadId)?.sourcePageUrl ?: return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(sourcePage), applicationContext, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_DOWNLOAD_ID, downloadId)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            notificationId(downloadId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(downloadStore.get(downloadId)?.fileName)
            .setContentText(applicationContext.getString(R.string.download_waiting_for_session))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        applicationContext.getSystemService(NotificationManager::class.java)
            .notify(notificationId(downloadId), notification)
    }

    private fun httpResponseCode(error: Throwable): Int? {
        var current: Throwable? = error
        while (current != null) {
            if (current is HttpDataSource.InvalidResponseCodeException) {
                return current.responseCode
            }
            current = current.cause
        }
        return HTTP_STATUS.find(error.stackTraceToString())
            ?.groupValues?.get(1)?.toIntOrNull()
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun classifyError(error: Exception): DownloadErrorCode {
        val responseCode = httpResponseCode(error)
        val code = when {
            error.message.orEmpty().contains("SOURCE_SESSION_EXPIRED", ignoreCase = true) -> DownloadErrorCode.EXPIRED_SESSION
            responseCode == 403 || responseCode == 401 -> DownloadErrorCode.FORBIDDEN
            responseCode == 429 || (responseCode != null && responseCode >= 500) -> DownloadErrorCode.NETWORK
            generateSequence<Throwable>(error) { it.cause }.any {
                it is java.net.SocketTimeoutException || it is java.io.InterruptedIOException ||
                it is java.net.UnknownHostException || it is java.net.SocketException
            } -> DownloadErrorCode.NETWORK
            error.message.orEmpty().contains("alan", ignoreCase = true) || error.message.orEmpty().contains("space", ignoreCase = true) ->
                DownloadErrorCode.NO_SPACE
            error.message.orEmpty().contains("range", ignoreCase = true) ->
                DownloadErrorCode.INVALID_RANGE
            error is androidx.media3.exoplayer.offline.DownloadException -> DownloadErrorCode.UNSUPPORTED_FORMAT
            else -> DownloadErrorCode.FILE_IO
        }
        com.sirketadi.videocep.browser.DebugLogger.logEvent(
            stage = "DOWNLOAD_ERROR_CLASSIFIED",
            reason = "Classified as $code. Error: ${error.javaClass.simpleName}, Message: ${error.message}"
        )
        return code
    }

    private fun errorData(message: String) =
        Data.Builder().putString(KEY_ERROR, message).build()

    private class ExpiredSessionException(message: String) : java.io.IOException(message)

    private suspend fun downloadSubtitle(subtitle: MediaSubtitle, output: File): String =
        withContext(Dispatchers.IO) {
            val document = fetchSubtitleDocument(subtitle.url, subtitle.headers, depth = 0)
            output.writeText(document.content, Charsets.UTF_8)
            document.mimeType
        }

    private suspend fun fetchSubtitleDocument(
        url: String,
        headers: Map<String, String>,
        depth: Int,
    ): SubtitleDocument {
        require(depth <= MAX_SUBTITLE_PLAYLIST_DEPTH) { "Altyazı listesi çok derin" }
        currentCoroutineContext().ensureActive()
        val response = httpClient.newCall(
            Request.Builder().url(url).apply {
                headers.forEach { (name, value) ->
                    if (name.isNotBlank() && value.isNotBlank()) header(name, value)
                }
            }.build(),
        ).execute()
        val (contentType, content) = response.use {
            if (!it.isSuccessful) error("Altyazı HTTP " + it.code)
            it.header("Content-Type") to
                readLimitedText(it.body?.byteStream() ?: error("Boş altyazı yanıtı"))
        }
        val isPlaylist = content.lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.startsWith("#EXTM3U") == true ||
            contentType.orEmpty().contains("mpegurl", ignoreCase = true)
        if (!isPlaylist) {
            val mimeType = when {
                contentType.orEmpty().contains("subrip", ignoreCase = true) -> "application/x-subrip"
                url.substringBefore('?').endsWith(".srt", ignoreCase = true) -> "application/x-subrip"
                else -> "text/vtt"
            }
            return SubtitleDocument(content, mimeType)
        }

        val entries = content.lineSequence()
            .map(String::trim)
            .filter { it.isNotBlank() && !it.startsWith('#') }
            .map { relative ->
                url.toHttpUrlOrNull()?.resolve(relative)?.toString()
                    ?: error("Geçersiz altyazı parça adresi")
            }
            .toList()
        require(entries.isNotEmpty()) { "Altyazı listesi boş" }
        if (content.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
            return fetchSubtitleDocument(entries.first(), headers, depth + 1)
        }
        val documents = buildList {
            entries.forEach { entry ->
                currentCoroutineContext().ensureActive()
                add(fetchSubtitleDocument(entry, headers, depth + 1).content)
            }
        }
        return SubtitleDocument(
            content = SubtitleDocumentMerger.mergeWebVtt(documents),
            mimeType = "text/vtt",
        )
    }

    private fun readLimitedText(input: java.io.InputStream): String {
        input.use { source ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val read = source.read(buffer)
                if (read < 0) break
                total += read
                require(total <= MAX_SUBTITLE_BYTES) { "Altyazı dosyası çok büyük" }
                output.write(buffer, 0, read)
            }
            return output.toString(Charsets.UTF_8.name())
        }
    }

    private data class SubtitleDocument(
        val content: String,
        val mimeType: String,
    )

    private suspend fun downloadDirect(
        downloadId: String,
        generation: Long,
        fileName: String,
        url: String,
        headers: Map<String, String>,
        output: File,
        mimeType: String? = null,
    ) = withContext(Dispatchers.IO) {
        val subState = if (mimeType?.startsWith("audio/") == true) "Ses indiriliyor" else "Video indiriliyor"
        val record = downloadStore.get(downloadId) ?: error("İndirme kaydı bulunamadı")
        val existingBytes = output.length()
        val validator = record.etag ?: record.lastModified
        fun createRequest(rangeStart: Long?) = Request.Builder().url(url).apply {
            headers.forEach { (name, value) ->
                if (name.isNotBlank() && value.isNotBlank()) header(name, value)
            }
            rangeStart?.let {
                header("Range", "bytes=$it-")
                validator?.let { value -> header("If-Range", value) }
            }
        }.build()

        val initialRequest = createRequest(existingBytes.takeIf { it > 0 })
        var response = httpClient.newCall(initialRequest).execute()
        if (response.code == 403 && initialRequest.header("Range") == null) {
            response.close()
            response = httpClient.newCall(
                initialRequest.newBuilder().header("Range", "bytes=0-").build(),
            ).execute()
        }
        response.use {
            if (it.code == 401 || it.code == 403 || it.code == 410) {
                throw ExpiredSessionException("Medya sunucusu HTTP " + it.code + " döndürdü")
            }
            val body = it.body ?: error("Boş medya yanıtı")
            val contentType = it.header("Content-Type").orEmpty()
            if (
                contentType.contains("text/html", ignoreCase = true) ||
                contentType.contains("application/xhtml", ignoreCase = true) ||
                contentType.contains("application/json", ignoreCase = true)
            ) {
                throw ExpiredSessionException("Medya yerine giriş sayfası döndürüldü")
            }
            val plan = RangeResponsePlanner.plan(
                existingBytes = existingBytes,
                responseCode = it.code,
                contentLength = body.contentLength(),
                contentRange = it.header("Content-Range"),
            )
            val responseEtag = it.header("ETag")
            val responseLastModified = it.header("Last-Modified")
            val remaining = plan.totalBytes?.minus(plan.initialBytes)?.coerceAtLeast(0)
            if (remaining != null && output.parentFile?.usableSpace?.let {
                    available -> available < remaining + MIN_FREE_SPACE_BYTES
                } == true
            ) error("Yeterli depolama alanı yok")
            downloadStore.updateIfGeneration(downloadId, generation) { current ->
                current.copy(
                    etag = responseEtag ?: current.etag,
                    lastModified = responseLastModified ?: current.lastModified,
                    expectedBytes = plan.totalBytes,
                )
            }
            if (plan.alreadyComplete) {
                publishProgress(downloadId, fileName, existingBytes, plan.totalBytes, 0, subState)
                return@use
            }

            body.byteStream().use { input ->
                FileOutputStream(output, plan.append).use { target ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var copied = plan.initialBytes
                    var lastBytes = copied
                    var lastUpdate = SystemClock.elapsedRealtime()
                    publishProgress(downloadId, fileName, copied, plan.totalBytes, 0, subState)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        ensureOwned(downloadId, generation)
                        val read = input.read(buffer)
                        if (read < 0) break
                        target.write(buffer, 0, read)
                        copied += read
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUpdate >= PROGRESS_INTERVAL_MS) {
                            val speed = ((copied - lastBytes) * 1000L) /
                                (now - lastUpdate).coerceAtLeast(1)
                            publishProgress(downloadId, fileName, copied, plan.totalBytes, speed, subState)
                            lastBytes = copied
                            lastUpdate = now
                        }
                    }
                    if (plan.totalBytes != null && copied != plan.totalBytes) {
                        error("Medya yanıtı beklenenden önce sona erdi")
                    }
                    publishProgress(downloadId, fileName, copied, plan.totalBytes, 0, subState)
                }
            }
        }
    }

    @UnstableApi
    private suspend fun downloadAdaptiveSegments(
        downloadId: String,
        generation: Long,
        fileName: String,
        url: String,
        kind: MediaKind,
        dataSourceFactory: androidx.media3.datasource.cache.CacheDataSource.Factory,
        cache: AdaptiveDownloadCache,
    ): Downloader = withContext(Dispatchers.IO) {
        if (DownloadEnqueuer.workingDirectory(applicationContext, downloadId).usableSpace <
            MIN_FREE_SPACE_BYTES
        ) error("Yeterli depolama alanı yok")

        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(
                if (kind == MediaKind.HLS) MimeTypes.APPLICATION_M3U8
                else MimeTypes.APPLICATION_MPD,
            )
            .build()
        val downloader: Downloader = if (kind == MediaKind.HLS) {
            HlsDownloader(mediaItem, dataSourceFactory)
        } else {
            DashDownloader(mediaItem, dataSourceFactory)
        }
        val noSpace = AtomicBoolean(false)
        val startedAt = SystemClock.elapsedRealtime()
        
        kotlinx.coroutines.coroutineScope {
            val cancellationJob = launch {
                try {
                    awaitCancellation()
                } finally {
                    downloader.cancel()
                }
            }
            try {
                runInterruptible {
                    downloader.download { totalBytes, downloadedBytes, percentDownloaded ->
                        if (downloadStore.get(downloadId)?.generation != generation) {
                            downloader.cancel()
                            return@download
                        }
                        val remaining = totalBytes.takeIf { it > 0 }
                            ?.minus(downloadedBytes)?.coerceAtLeast(0)
                        if (remaining != null &&
                            DownloadEnqueuer.workingDirectory(
                                applicationContext,
                                downloadId,
                            ).usableSpace < remaining + MIN_FREE_SPACE_BYTES
                        ) {
                            noSpace.set(true)
                            downloader.cancel()
                            return@download
                        }
                        publishSegmentProgress(
                            downloadId = downloadId,
                            fileName = fileName,
                            downloadedBytes = downloadedBytes.coerceAtLeast(cache.cachedBytes),
                            totalBytes = totalBytes.takeIf { it > 0 },
                            percent = percentDownloaded,
                            elapsedMillis = SystemClock.elapsedRealtime() - startedAt,
                            subState = "Segmentler indiriliyor",
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                downloader.cancel()
                throw cancelled
            } catch (interrupted: InterruptedException) {
                downloader.cancel()
                throw interrupted
            } finally {
                cancellationJob.cancel()
                if (noSpace.get()) {
                    error("Yeterli depolama alanı yok")
                }
                currentCoroutineContext().ensureActive()
                if (Thread.interrupted()) throw InterruptedException()
            }
        }
        ensureOwned(downloadId, generation)
        downloader
    }

    private fun publishSegmentProgress(
        downloadId: String,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long?,
        percent: Float,
        elapsedMillis: Long,
        subState: String? = null,
    ) {
        val progress = when {
            percent >= 0 -> percent.toInt().coerceIn(0, 100)
            totalBytes != null && totalBytes > 0 ->
                ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
            else -> -1
        }
        val speed = if (elapsedMillis > 0) {
            (downloadedBytes * 1000L) / elapsedMillis
        } else {
            0
        }
        val eta = DownloadProgressEstimator.fromBytes(
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            speedBytesPerSecond = speed,
        )
        val data = Data.Builder()
            .putInt(KEY_PROGRESS, progress)
            .putLong(KEY_BYTES_DOWNLOADED, downloadedBytes)
            .putLong(KEY_TOTAL_BYTES, totalBytes ?: -1)
            .putLong(KEY_SPEED_BPS, speed)
            .putLong(KEY_ETA_SECONDS, eta ?: -1)
            .apply { if (subState != null) putString(KEY_SUB_STATE, subState) }
            .build()
        setProgressAsync(data)
        throttleForegroundAsync(downloadId, fileName, progress, subState)
    }
    private suspend fun publishProgressAsync(
        downloadId: String,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long?,
        speed: Long,
        eta: Long?,
        subState: String? = null,
    ) {
        val progress = totalBytes
            ?.takeIf { it > 0 }
            ?.let { ((downloadedBytes * 100) / it).toInt().coerceIn(0, 100) }
            ?: -1
        com.sirketadi.videocep.browser.DebugLogger.logEvent(
            stage = "DOWNLOAD_PROGRESS",
            downloadId = downloadId,
            reason = "Progress: $progress%, Downloaded: $downloadedBytes, Total: $totalBytes, Speed: $speed, ETA: $eta, SubState: $subState"
        )

        val data = Data.Builder()
            .putInt(KEY_PROGRESS, progress)
            .putLong(KEY_BYTES_DOWNLOADED, downloadedBytes)
            .putLong(KEY_TOTAL_BYTES, totalBytes ?: -1)
            .putLong(KEY_SPEED_BPS, speed)
            .putLong(KEY_ETA_SECONDS, eta ?: -1)
            .apply { if (subState != null) putString(KEY_SUB_STATE, subState) }
            .build()
        setProgressAsync(data)
        throttleForegroundAsync(downloadId, fileName, progress, subState)
    }

    private suspend fun publishProgress(
        downloadId: String,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long?,
        speedBytesPerSecond: Long,
        subState: String? = null,
    ) {
        val progress = totalBytes
            ?.takeIf { it > 0 }
            ?.let { ((downloadedBytes * 100) / it).toInt().coerceIn(0, 100) }
            ?: -1
        val etaSeconds = DownloadProgressEstimator.fromBytes(
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            speedBytesPerSecond = speedBytesPerSecond,
        )
        val data = Data.Builder()
            .putInt(KEY_PROGRESS, progress)
            .putLong(KEY_BYTES_DOWNLOADED, downloadedBytes)
            .putLong(KEY_TOTAL_BYTES, totalBytes ?: -1)
            .putLong(KEY_SPEED_BPS, speedBytesPerSecond)
            .putLong(KEY_ETA_SECONDS, etaSeconds ?: -1)
            .apply { if (subState != null) putString(KEY_SUB_STATE, subState) }
            .build()
        setProgress(data)
        throttleForeground(downloadId, fileName, progress, subState)
    }

    @UnstableApi
    private suspend fun exportAdaptive(
        downloadId: String,
        fileName: String,
        url: String,
        kind: MediaKind,
        output: File,
        cachedDataSourceFactory: DataSource.Factory,
    ) = withContext(Dispatchers.Main) {
        val handler = Handler(Looper.getMainLooper())
        var transformer: Transformer? = null
        var progressPoll: Runnable? = null
        var reachedTerminalCallback = false
        try {
            suspendCancellableCoroutine { continuation ->
                val startedAt = SystemClock.elapsedRealtime()
                val progressHolder = ProgressHolder()
                val mediaSourceFactory = DefaultMediaSourceFactory(cachedDataSourceFactory)
                val decoderFactory = DefaultDecoderFactory.Builder(applicationContext).build()
                val assetLoaderFactory = ExoPlayerAssetLoader.Factory(
                    applicationContext,
                    decoderFactory,
                    Clock.DEFAULT,
                    mediaSourceFactory,
                )
                val activeTransformer = Transformer.Builder(applicationContext)
                    .setAssetLoaderFactory(assetLoaderFactory)
                    .addListener(
                        object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, result: ExportResult) {
                                reachedTerminalCallback = true
                                handler.removeCallbacksAndMessages(null)
                                if (continuation.isActive) {
                                    publishAdaptiveProgress(downloadId, fileName, 100, 0)
                                    continuation.resume(Unit)
                                }
                            }

                            override fun onError(
                                composition: Composition,
                                result: ExportResult,
                                exception: ExportException,
                            ) {
                                reachedTerminalCallback = true
                                handler.removeCallbacksAndMessages(null)
                                if (continuation.isActive) {
                                    continuation.resumeWithException(exception)
                                }
                            }
                        },
                    )
                    .build()
                transformer = activeTransformer
                val poll = object : Runnable {
                    override fun run() {
                        if (!continuation.isActive) return
                        val state = activeTransformer.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val progress = progressHolder.progress.coerceIn(0, 100)
                            val etaSeconds = DownloadProgressEstimator.fromProgress(
                                progress = progress,
                                elapsedMillis = SystemClock.elapsedRealtime() - startedAt,
                            )
                            publishAdaptiveProgress(downloadId, fileName, progress, etaSeconds, "Dosya doğrulanıyor")
                        }
                        if (continuation.isActive) {
                            handler.postDelayed(this, ADAPTIVE_PROGRESS_INTERVAL_MS)
                        }
                    }
                }
                progressPoll = poll
                val mime = if (kind == MediaKind.HLS) {
                    MimeTypes.APPLICATION_M3U8
                } else {
                    MimeTypes.APPLICATION_MPD
                }
                val mediaItem = MediaItem.Builder().setUri(url).setMimeType(mime).build()
                activeTransformer.start(mediaItem, output.absolutePath)
                handler.post(poll)
            }
        } finally {
            progressPoll?.let(handler::removeCallbacks)
            if (!reachedTerminalCallback) {
                runCatching { transformer?.cancel() }
            }
        }
    }

    @androidx.media3.common.util.UnstableApi
    private fun probeUrl(
        tagPrefix: String,
        urlString: String,
        headers: Map<String, String>,
    ): Boolean {
        try {
            val request = Request.Builder().url(urlString).apply {
                headers.forEach { (name, value) ->
                    if (name.isNotBlank() && value.isNotBlank()) header(name, value)
                }
                header("Range", "bytes=0-1024")
            }.build()
            return httpClient.newCall(request).execute().use { response ->
                val status = response.code
                val contentType = response.header("Content-Type").orEmpty()
                com.sirketadi.videocep.browser.DebugLogger.log(
                    "${tagPrefix}_HTTP_PROBE",
                    "status: $status | Content-Type: $contentType | URL: $urlString",
                )
                if (status !in 200..299) {
                    throw IllegalStateException("HTTP Hatalı: $status")
                }
                if (contentType.contains("text/") || contentType.contains("html")) {
                    throw IllegalStateException("Geçersiz içerik tipi: $contentType")
                }
                val buffer = ByteArray(1024)
                val bytesRead = response.body?.byteStream()?.read(buffer) ?: -1
                val atoms = mutableListOf<String>()
                var offset = 0
                while (bytesRead > 0 && offset + 8 <= bytesRead) {
                    val size = java.nio.ByteBuffer.wrap(buffer, offset, 4)
                        .order(java.nio.ByteOrder.BIG_ENDIAN).int
                    if (size < 8 || offset + size > bytesRead) break
                    atoms += String(buffer, offset + 4, 4, Charsets.US_ASCII)
                    offset += size
                }
                val valid = atoms.contains("ftyp")
                com.sirketadi.videocep.browser.DebugLogger.log(
                    "${tagPrefix}_PROBE_RESULT",
                    "isValidMp4: $valid",
                )
                valid
            }
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            com.sirketadi.videocep.browser.DebugLogger.log("${tagPrefix}_PROBE_RESULT", "isValidMp4: false (Exception: ${e.message})")
            throw IllegalStateException("Kaynak okunamadı: ${e.message}")
        }
    }

    @androidx.media3.common.util.UnstableApi
    private suspend fun exportMerged(
        downloadId: String,
        fileName: String,
        videoUrl: String,
        audioUrl: String,
        videoHeaders: Map<String, String>,
        audioHeaders: Map<String, String>,
        output: File,
    ) = withContext(Dispatchers.Main) {
        val isVideoValid = withContext(Dispatchers.IO) {
            probeUrl("VIDEO_INPUT", videoUrl, videoHeaders)
        }
        val isAudioValid = withContext(Dispatchers.IO) {
            probeUrl("AUDIO_INPUT", audioUrl, audioHeaders)
        }
        
        if (!isVideoValid || !isAudioValid) {
            com.sirketadi.videocep.browser.DebugLogger.log("MERGE_INPUT_WARNING", "Probe failed to validate standalone MP4, but continuing to Transformer...")
        }

        val handler = Handler(Looper.getMainLooper())
        var transformer: Transformer? = null
        var progressPoll: Runnable? = null
        var reachedTerminalCallback = false
        try {
            suspendCancellableCoroutine { continuation ->
                val startedAt = SystemClock.elapsedRealtime()
                val progressHolder = ProgressHolder()
                val upstreamFactory = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(
                    httpClient,
                )
                val dataSourceFactory = ResolvingDataSource.Factory(
                    upstreamFactory,
                    object : ResolvingDataSource.Resolver {
                        override fun resolveDataSpec(
                            dataSpec: androidx.media3.datasource.DataSpec,
                        ): androidx.media3.datasource.DataSpec {
                            val requestHeaders = when (dataSpec.uri.toString()) {
                                videoUrl -> videoHeaders
                                audioUrl -> audioHeaders
                                else -> emptyMap()
                            }
                            return dataSpec.withRequestHeaders(requestHeaders)
                        }
                    },
                )
                val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
                val decoderFactory = DefaultDecoderFactory.Builder(applicationContext).build()
                val activeTransformer = Transformer.Builder(applicationContext)
                    .setAssetLoaderFactory(
                        ExoPlayerAssetLoader.Factory(
                            applicationContext,
                            decoderFactory,
                            Clock.DEFAULT,
                            mediaSourceFactory,
                        ),
                    )
                    .addListener(
                        object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, result: ExportResult) {
                                com.sirketadi.videocep.browser.DebugLogger.log("MERGE_FINISHED", "Export completed successfully")
                                com.sirketadi.videocep.browser.DebugLogger.log("OUTPUT_PROBE_START", "Probing transformer output...")
                                
                                val extractor = android.media.MediaExtractor()
                                try {
                                    extractor.setDataSource(output.absolutePath)
                                    val trackCount = extractor.trackCount
                                    var audioCount = 0
                                    var videoCount = 0
                                    for (i in 0 until trackCount) {
                                        val format = extractor.getTrackFormat(i)
                                        val mime = format.getString(android.media.MediaFormat.KEY_MIME) ?: ""
                                        if (mime.startsWith("audio/")) audioCount++
                                        if (mime.startsWith("video/")) videoCount++
                                    }
                                    com.sirketadi.videocep.browser.DebugLogger.log("OUTPUT_PROBE_RESULT", "Video track count: $videoCount | Audio track count: $audioCount")
                                } catch (e: Exception) {
                                    com.sirketadi.videocep.browser.DebugLogger.log("OUTPUT_PROBE_RESULT", "Error probing output: ${e.message}")
                                } finally {
                                    extractor.release()
                                }

                                reachedTerminalCallback = true
                                handler.removeCallbacksAndMessages(null)
                                if (continuation.isActive) {
                                    publishAdaptiveProgress(downloadId, fileName, 100, 0)
                                    continuation.resume(Unit)
                                }
                            }

                            override fun onError(
                                composition: Composition,
                                result: ExportResult,
                                exception: ExportException,
                            ) {
                                com.sirketadi.videocep.browser.DebugLogger.log("MERGE_FINISHED", "Failed with Error: ${exception.message}")
                                com.sirketadi.videocep.browser.DebugLogger.log("FFMPEG_EXIT_CODE", "N/A - Media3 Exception: ${exception.errorCode}")
                                
                                var cause: Throwable? = exception.cause
                                var causeDepth = 1
                                while (cause != null) {
                                    com.sirketadi.videocep.browser.DebugLogger.log("MERGE_ERROR_CAUSE", "Cause $causeDepth: ${cause.javaClass.name}: ${cause.message}")
                                    cause = cause.cause
                                    causeDepth++
                                }
                                
                                reachedTerminalCallback = true
                                handler.removeCallbacksAndMessages(null)
                                if (continuation.isActive) {
                                    continuation.resumeWithException(exception)
                                }
                            }
                        },
                    )
                    .build()
                transformer = activeTransformer
                val poll = object : Runnable {
                    override fun run() {
                        if (!continuation.isActive) return
                        val state = activeTransformer.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val progress = progressHolder.progress.coerceIn(0, 100)
                            val etaSeconds = DownloadProgressEstimator.fromProgress(
                                progress = progress,
                                elapsedMillis = SystemClock.elapsedRealtime() - startedAt,
                            )
                            publishAdaptiveProgress(downloadId, fileName, progress, etaSeconds, "Ses ve video birleştiriliyor")
                        }
                        if (continuation.isActive) {
                            handler.postDelayed(this, ADAPTIVE_PROGRESS_INTERVAL_MS)
                        }
                    }
                }
                progressPoll = poll
                
                val videoItem = EditedMediaItem.Builder(MediaItem.fromUri(videoUrl)).build()
                val audioItem = EditedMediaItem.Builder(MediaItem.fromUri(audioUrl)).build()
                val composition = Composition.Builder(
                    listOf(
                        EditedMediaItemSequence.Builder(videoItem).build(),
                        EditedMediaItemSequence.Builder(audioItem).build()
                    )
                ).build()
                
                com.sirketadi.videocep.browser.DebugLogger.log("MERGE_STARTED", "Starting Media3 Transformer...")
                com.sirketadi.videocep.browser.DebugLogger.log("FFMPEG_COMMAND", "N/A - Using Media3 Transformer instead of FFmpeg")
                activeTransformer.start(composition, output.absolutePath)
                handler.post(poll)
            }
        } finally {
            progressPoll?.let(handler::removeCallbacks)
            if (!reachedTerminalCallback) {
                runCatching { transformer?.cancel() }
            }
        }
    }

    private fun publishAdaptiveProgress(
        downloadId: String,
        fileName: String,
        progress: Int,
        etaSeconds: Long?,
        subState: String? = null,
    ) {
        val data = Data.Builder()
            .putInt(KEY_PROGRESS, progress)
            .putLong(KEY_BYTES_DOWNLOADED, 0)
            .putLong(KEY_TOTAL_BYTES, -1)
            .putLong(KEY_SPEED_BPS, 0)
            .putLong(KEY_ETA_SECONDS, etaSeconds ?: -1)
            .apply { if (subState != null) putString(KEY_SUB_STATE, subState) }
            .build()
        setProgressAsync(data)
        throttleForegroundAsync(downloadId, fileName, progress, subState)
    }

    private fun publishToDownloads(source: File, fileName: String, mimeType: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VideoCep")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = applicationContext.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("İndirilenler dosyası oluşturulamadı")
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    source.inputStream().use { it.copyTo(output) }
                } ?: error("İndirilenler dosyası açılamadı")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                source.delete()
                return uri
            } catch (error: Exception) {
                resolver.delete(uri, null, null)
                throw error
            }
        }

        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "VideoCep",
        ).apply { mkdirs() }
        val destination = uniqueDestination(directory, fileName)
        source.copyTo(destination, overwrite = false)
        source.delete()
        return Uri.fromFile(destination)
    }

    private fun uniqueDestination(directory: File, fileName: String): File {
        val requested = File(directory, fileName)
        if (!requested.exists()) return requested
        val baseName = fileName.substringBeforeLast('.', fileName)
        val extension = fileName.substringAfterLast('.', "")
        for (index in 1..9_999) {
            val candidateName = if (extension.isBlank()) {
                "$baseName ($index)"
            } else {
                "$baseName ($index).$extension"
            }
            val candidate = File(directory, candidateName)
            if (!candidate.exists()) return candidate
        }
        return File(directory, "$baseName-${System.currentTimeMillis()}" +
            extension.takeIf(String::isNotBlank)?.let { ".$it" }.orEmpty())
    }

    private fun deletePublishedOutput(uri: Uri) {
        runCatching {
            if (uri.scheme.equals("file", ignoreCase = true)) {
                uri.path?.let(::File)?.delete()
            } else {
                applicationContext.contentResolver.delete(uri, null, null)
            }
        }
    }

    private fun createForegroundInfo(
        downloadId: String,
        fileName: String,
        progress: Int?,
    ): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    applicationContext.getString(R.string.downloads),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val intent = Intent(applicationContext, com.sirketadi.videocep.MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_DESTINATION, MainActivity.DESTINATION_DOWNLOADS)
            putExtra(MainActivity.EXTRA_DOWNLOAD_ID, downloadId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = android.app.PendingIntent.getActivity(
            applicationContext,
            notificationId(downloadId),
            intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(fileName)
            .setContentText(
                progress?.takeIf { it >= 0 }?.let { "$it%" }
                    ?: applicationContext.getString(R.string.resolving),
            )
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setProgress(100, progress?.coerceAtLeast(0) ?: 0, progress == null || progress < 0)
        
        val notificationId = notificationId(downloadId)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId,
                notification.build(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(notificationId, notification.build())
        }
    }

    private fun throttleForegroundAsync(downloadId: String, fileName: String, progress: Int, subState: String?) {
        val now = android.os.SystemClock.elapsedRealtime()
        val isSignificantChange = progress == 100 || progress < 0 || subState != lastNotificationSubState
        if (isSignificantChange || now - lastNotificationTime >= 2000L) {
            com.sirketadi.videocep.browser.DebugLogger.log("PERF_NOTIFICATION_UPDATE", "Notification updated for $downloadId")
            setForegroundAsync(createForegroundInfo(downloadId, fileName, progress))
            lastNotificationTime = now
            lastNotificationProgress = progress
            lastNotificationSubState = subState
        }
    }

    private suspend fun throttleForeground(downloadId: String, fileName: String, progress: Int, subState: String?) {
        val now = android.os.SystemClock.elapsedRealtime()
        val isSignificantChange = progress == 100 || progress < 0 || subState != lastNotificationSubState
        if (isSignificantChange || now - lastNotificationTime >= 2000L) {
            com.sirketadi.videocep.browser.DebugLogger.log("PERF_NOTIFICATION_UPDATE", "Notification updated for $downloadId")
            setForeground(createForegroundInfo(downloadId, fileName, progress))
            lastNotificationTime = now
            lastNotificationProgress = progress
            lastNotificationSubState = subState
        }
    }

    private fun outputMimeType(name: String): String = when (name.substringAfterLast('.').lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "webm" -> "video/webm"
        "wav" -> "audio/wav"
        else -> "video/mp4"
    }

    companion object {
        const val DOWNLOAD_TAG = "videocep_download"
        const val DOWNLOAD_ID_TAG_PREFIX = "download_id:"
        const val TITLE_TAG_PREFIX = "title:"
        const val KEY_DOWNLOAD_ID = "download_id"
        const val KEY_GENERATION = "generation"
        const val KEY_URL = "url"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_MEDIA_KIND = "media_kind"
        const val KEY_MIME_TYPE = "mime_type"
        const val KEY_PROGRESS = "progress"
        const val KEY_BYTES_DOWNLOADED = "bytes_downloaded"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_SPEED_BPS = "speed_bps"
        const val KEY_ETA_SECONDS = "eta_seconds"
        const val KEY_SUB_STATE = "sub_state"
        const val KEY_OUTPUT_URI = "output_uri"
        const val KEY_OUTPUT_NAME = "output_name"
        const val KEY_ERROR = "error"

        internal fun cancelNotification(context: Context, downloadId: String) {
            context.getSystemService(NotificationManager::class.java)
                .cancel(notificationId(downloadId))
        }

        internal fun notificationId(downloadId: String): Int =
            downloadId.hashCode().and(Int.MAX_VALUE).coerceAtLeast(1)

        private const val CHANNEL_ID = "videocep_downloads"
        private const val MAX_RETRIES = 2
        private const val PROGRESS_INTERVAL_MS = 750L
        private const val ADAPTIVE_PROGRESS_INTERVAL_MS = 500L
        private const val MAX_SUBTITLE_BYTES = 20 * 1024 * 1024
        private const val MAX_SUBTITLE_PLAYLIST_DEPTH = 3
        private const val MIN_FREE_SPACE_BYTES = 32L * 1024 * 1024
        private val HTTP_STATUS = Regex("HTTP\\s+(401|403|410)", RegexOption.IGNORE_CASE)
    }
}
