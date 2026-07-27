package com.sirketadi.videocep.download

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.sirketadi.videocep.browser.MediaKind
import com.sirketadi.videocep.browser.MediaRequestHeaders
import com.sirketadi.videocep.browser.MediaSubtitle
import com.sirketadi.videocep.browser.MediaVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.util.UUID

object DownloadEnqueuer {
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun enqueue(context: Context, variant: MediaVariant, wifiOnly: Boolean): UUID {
        val appContext = context.applicationContext
        val downloadId = UUID.randomUUID().toString()
        val record = DownloadRecord(
            id = downloadId,
            workId = "",
            fileName = createFileName(variant),
            mediaKind = variant.kind,
            mimeType = outputMimeType(variant),
            wifiOnly = wifiOnly,
            createdAt = System.currentTimeMillis(),
            state = DownloadState.QUEUED,
            subtitleLabel = variant.selectedSubtitle?.label,
            subtitleLanguage = variant.selectedSubtitle?.language,
            subtitleMimeType = variant.selectedSubtitle?.mimeType,
        )
        val currentHeaders = MediaRequestHeaders.refreshTargetCookie(
            headers = variant.headers,
            mediaUrl = variant.url,
            sourcePageUrl = null,
            cookieProvider = { url -> CookieManager.getInstance().getCookie(url) },
        )
        val subtitle = variant.selectedSubtitle?.let { selected ->
            val subtitleHeaders = MediaRequestHeaders.refreshTargetCookie(
                headers = currentHeaders + selected.headers,
                mediaUrl = selected.url,
                sourcePageUrl = null,
                cookieProvider = { url -> CookieManager.getInstance().getCookie(url) },
            )
            selected.copy(headers = MediaRequestHeaders.forDownload(subtitleHeaders))
        }
        val audioHeaders = variant.audioUrl?.let { audioUrl ->
            MediaRequestHeaders.forDownload(
                MediaRequestHeaders.refreshTargetCookie(
                    headers = variant.audioHeaders.ifEmpty { currentHeaders },
                    mediaUrl = audioUrl,
                    sourcePageUrl = null,
                    cookieProvider = { url -> CookieManager.getInstance().getCookie(url) },
                ),
            )
        }.orEmpty()

        val store = DownloadStore(appContext)
        val sessionStore = SessionHeaderStore(appContext)
        val existingRecord = store.getAll().firstOrNull { record ->
            if (record.state in setOf(
                    DownloadState.CANCELLED,
                    DownloadState.FAILED,
                    DownloadState.PAUSED,
                    DownloadState.FETCHING_METADATA,
                )
            ) {
                return@firstOrNull false
            }
            val session = sessionStore.get(record.id) ?: return@firstOrNull false
            val requestedRecipe = variant.instagramRecipe
            val storedRecipe = session.instagramRecipe
            if (requestedRecipe != null || storedRecipe != null) {
                return@firstOrNull requestedRecipe != null && storedRecipe != null &&
                    storedRecipe.sameDownloadIdentity(requestedRecipe)
            }
            val isSameVideo = session.url.substringBefore("?") == variant.url.substringBefore("?")
            val isSameAudio = session.audioUrl?.substringBefore("?") == variant.audioUrl?.substringBefore("?")
            isSameVideo && isSameAudio
        }
        if (existingRecord != null) {
            existingRecord.workId.toUuidOrNull()?.let { return it }
            // A legacy/corrupted record must not leak a random identifier that is
            // unknown to WorkManager. Replace it with a real, tracked request.
            return enqueueRecord(
                appContext,
                existingRecord.copy(paused = false, state = DownloadState.QUEUED),
            )
        }

        refreshWaitingDownload(
            context = appContext,
            variant = variant,
            headers = MediaRequestHeaders.forDownload(currentHeaders),
            audioHeaders = audioHeaders,
            subtitle = subtitle,
        )?.let { return it }

        return try {
            SessionHeaderStore(appContext).put(
                id = downloadId,
                url = variant.url,
                audioUrl = variant.audioUrl,
                headers = MediaRequestHeaders.forDownload(currentHeaders),
                audioHeaders = audioHeaders,
                subtitle = subtitle,
                sourcePageUrl = currentHeaders.entries.firstOrNull {
                    it.key.equals("Referer", ignoreCase = true)
                }?.value,
                qualityHeight = variant.height,
                qualityBandwidth = variant.bandwidth,
                instagramRecipe = variant.instagramRecipe,
            )
            enqueueRecord(appContext, record)
        } catch (error: Exception) {
            SessionHeaderStore(appContext).remove(downloadId)
            store.remove(downloadId)
            workingDirectory(appContext, downloadId).deleteRecursively()
            throw error
        }
    }

    private fun refreshWaitingDownload(
        context: Context,
        variant: MediaVariant,
        headers: Map<String, String>,
        audioHeaders: Map<String, String>,
        subtitle: MediaSubtitle?,
    ): UUID? {
        val targetSource = headers.entries.firstOrNull {
            it.key.equals("Referer", ignoreCase = true)
        }?.value?.let(Uri::parse)?.host ?: return null
        val store = DownloadStore(context)
        val matches = store.getAll().filter { record ->
            if (record.state != DownloadState.FETCHING_METADATA || record.mediaKind != variant.kind) {
                return@filter false
            }
            val recipe = SessionHeaderStore(context).get(record.id) ?: return@filter false
            val requestedInstagramRecipe = variant.instagramRecipe
            if (requestedInstagramRecipe != null) {
                val storedInstagramRecipe = recipe.instagramRecipe ?: return@filter false
                return@filter storedInstagramRecipe.sameDownloadIdentity(requestedInstagramRecipe)
            }
            val sourceMatches = recipe.sourcePageUrl?.let(Uri::parse)?.host
                ?.equals(targetSource, ignoreCase = true) == true
            val mediaIdentityMatches =
                recipe.url.substringBefore('?').trimEnd('/') ==
                    variant.url.substringBefore('?').trimEnd('/') &&
                recipe.audioUrl?.substringBefore('?') ==
                    variant.audioUrl?.substringBefore('?')
            val qualityMatches = recipe.qualityHeight == null ||
                recipe.qualityHeight == variant.height
            sourceMatches && mediaIdentityMatches && qualityMatches
        }
        if (matches.size != 1) return null
        val record = matches.single()
        val sessionStore = SessionHeaderStore(context)
        val recipe = sessionStore.get(record.id) ?: return null
        val replacementWorkId = UUID.randomUUID()
        controllerScope.launch {
            DownloadExecutionCoordinator.serialized(record.id) {
                val latest = store.get(record.id) ?: return@serialized
                if (!cancelWorkAndAwait(context, latest)) {
                    store.update(record.id) {
                        it.copy(
                            state = DownloadState.FAILED,
                            errorCode = DownloadErrorCode.FILE_IO,
                            errorMessage = "Bekleyen indirme güvenli biçimde yenilenemedi.",
                        )
                    }
                    return@serialized
                }
                val stopped = DownloadExecutionCoordinator.awaitStopped(record.id)
                if (!stopped) {
                    com.sirketadi.videocep.browser.DebugLogger.log(
                        "DOWNLOAD_REFRESH_STOP_TIMEOUT",
                        "downloadId=${record.id}",
                    )
                    store.update(record.id) {
                        it.copy(
                            state = DownloadState.FAILED,
                            errorCode = DownloadErrorCode.FILE_IO,
                            errorMessage = "Önceki indirme işlemi durmadığı için kaynak yenilenemedi.",
                        )
                    }
                    return@serialized
                }

                // Do not replace the encrypted request context until the previous
                // worker is confirmed stopped. Otherwise an old FETCHING_METADATA
                // worker can wake up and consume the new video's URL/headers.
                try {
                    sessionStore.put(
                        id = record.id,
                        url = variant.url,
                        audioUrl = variant.audioUrl,
                        headers = headers,
                        audioHeaders = audioHeaders,
                        subtitle = subtitle,
                        sourcePageUrl = recipe.sourcePageUrl,
                        qualityHeight = recipe.qualityHeight,
                        qualityBandwidth = recipe.qualityBandwidth,
                        instagramRecipe = variant.instagramRecipe ?: recipe.instagramRecipe,
                    )
                    enqueueRecord(
                        context,
                        latest.copy(state = DownloadState.QUEUED),
                        requestId = replacementWorkId,
                    )
                } catch (error: Exception) {
                    runCatching {
                        sessionStore.put(
                            id = record.id,
                            url = recipe.url,
                            audioUrl = recipe.audioUrl,
                            headers = recipe.headers,
                            audioHeaders = recipe.audioHeaders,
                            subtitle = recipe.subtitle,
                            sourcePageUrl = recipe.sourcePageUrl,
                            qualityHeight = recipe.qualityHeight,
                            qualityBandwidth = recipe.qualityBandwidth,
                            instagramRecipe = recipe.instagramRecipe,
                        )
                    }
                    store.update(record.id) {
                        it.copy(
                            state = DownloadState.FAILED,
                            errorCode = DownloadErrorCode.FILE_IO,
                            errorMessage = "Yeni indirme isteği kuyruğa alınamadı.",
                        )
                    }
                    com.sirketadi.videocep.browser.DebugLogger.log(
                        "DOWNLOAD_REFRESH_ENQUEUE_FAILED",
                        "downloadId=${record.id} | type=${error.javaClass.simpleName}",
                    )
                }
            }
        }
        return replacementWorkId
    }

    suspend fun pause(context: Context, record: DownloadRecord): Boolean =
        DownloadExecutionCoordinator.serialized(record.id) {
            withContext(Dispatchers.IO) {
                val appContext = context.applicationContext
                val store = DownloadStore(appContext)
                val latest = store.get(record.id) ?: return@withContext false
                if (latest.outputUri != null) return@withContext false
                val cancellationRequested = cancelWorkAndAwait(appContext, latest)
                if (!cancellationRequested) return@withContext false
                if (!DownloadExecutionCoordinator.awaitStopped(latest.id)) return@withContext false
                store.update(latest.id) {
                    it.copy(
                        state = DownloadState.PAUSED,
                        paused = true,
                        generation = it.generation + 1,
                        errorCode = null,
                        errorMessage = null,
                    )
                }
            }
        }

    suspend fun resume(context: Context, record: DownloadRecord): UUID? =
        DownloadExecutionCoordinator.serialized(record.id) {
            withContext(Dispatchers.IO) {
                val appContext = context.applicationContext
                val store = DownloadStore(appContext)
                val latest = store.get(record.id) ?: return@withContext null
                require(latest.outputUri == null) { "A completed download cannot be resumed" }
                if (!cancelWorkAndAwait(appContext, latest)) return@withContext null
                if (!DownloadExecutionCoordinator.awaitStopped(latest.id)) return@withContext null
                enqueueRecord(
                    appContext,
                    latest.copy(
                        paused = false,
                        state = DownloadState.QUEUED,
                        errorCode = null,
                        errorMessage = null,
                    ),
                )
            }
        }

    fun reconcile(context: Context) {
        val appContext = context.applicationContext
        controllerScope.launch {
            val store = DownloadStore(appContext)
            store.getAll().forEach { migrateLegacyTemporaryFiles(appContext, it.id) }
            store.getAll().filter { it.outputUri != null }.forEach { record ->
                val exists = record.outputUri?.let { outputExists(appContext, Uri.parse(it)) } == true
                if (!exists) {
                    SessionHeaderStore(appContext).remove(record.id)
                    workingDirectory(appContext, record.id).deleteRecursively()
                    store.remove(record.id)
                } else {
                    if (record.state != DownloadState.COMPLETED || record.paused) {
                        store.update(record.id) {
                            it.copy(
                                state = DownloadState.COMPLETED,
                                paused = false,
                                errorCode = null,
                                errorMessage = null,
                            )
                        }
                    }
                    SessionHeaderStore(appContext).remove(record.id)
                    workingDirectory(appContext, record.id).deleteRecursively()
                }
            }
            val workById = runCatching {
                WorkManager.getInstance(appContext)
                    .getWorkInfosByTag(VideoDownloadWorker.DOWNLOAD_TAG).get()
                    .associateBy { it.id.toString() }
            }.getOrDefault(emptyMap())
            store.getAll().filter {
                it.outputUri == null &&
                    it.state !in setOf(
                        DownloadState.PAUSED,
                        DownloadState.CANCELLED,
                        DownloadState.FETCHING_METADATA,
                        DownloadState.FAILED,
                    )
            }.forEach { record ->
                val work = workById[record.workId]
                if (work == null || work.state.isFinished) {
                    resume(appContext, record)
                } else {
                    store.update(record.id) {
                        it.copy(
                            state = when (work.state) {
                                androidx.work.WorkInfo.State.RUNNING -> it.state
                                androidx.work.WorkInfo.State.ENQUEUED,
                                androidx.work.WorkInfo.State.BLOCKED -> DownloadState.QUEUED
                                else -> it.state
                            },
                        )
                    }
                }
            }
        }
    }

    fun updateNetworkConstraint(context: Context, wifiOnly: Boolean) {
        val appContext = context.applicationContext
        controllerScope.launch {
            DownloadStore(appContext).getAll()
                .filter { !it.paused && it.outputUri == null && it.wifiOnly != wifiOnly }
                .forEach { record ->
                    DownloadExecutionCoordinator.serialized(record.id) {
                        val latest = DownloadStore(appContext).get(record.id)
                            ?: return@serialized
                        if (!cancelWorkAndAwait(appContext, latest)) return@serialized
                        if (!DownloadExecutionCoordinator.awaitStopped(latest.id)) return@serialized
                        enqueueRecord(appContext, latest.copy(wifiOnly = wifiOnly))
                    }
                }
        }
    }

    suspend fun delete(context: Context, record: DownloadRecord): DeleteResult =
        DownloadExecutionCoordinator.serialized(record.id) {
            withContext(Dispatchers.IO) {
                val appContext = context.applicationContext
                val store = DownloadStore(appContext)
                val latest = store.get(record.id) ?: record
                com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "DELETE_REQUESTED", candidateId = latest.id, reason = "Delete requested for workId: ${latest.workId}, state: ${latest.state}")
                store.update(latest.id) {
                    it.copy(
                        state = DownloadState.CANCELLED,
                        generation = it.generation + 1,
                    )
                }
                val cancellationRequested = cancelWorkAndAwait(appContext, latest)
                com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "WORK_CANCEL_REQUESTED", candidateId = latest.id)
                val workerStopped = cancellationRequested &&
                    DownloadExecutionCoordinator.awaitStopped(latest.id)
                com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "WORK_CANCEL_RESULT", candidateId = latest.id, reason = "workerStopped: $workerStopped")
                if (!workerStopped) {
                    store.update(latest.id) {
                        it.copy(
                            state = DownloadState.FAILED,
                            errorCode = DownloadErrorCode.FILE_IO,
                            errorMessage = "Çalışan indirme güvenli biçimde durdurulamadı. Silmeyi tekrar deneyin.",
                        )
                    }
                    return@withContext DeleteResult(
                        recordRemoved = false,
                        workCancelled = cancellationRequested,
                        notificationCleared = false,
                        outputDeleted = false,
                        temporaryDeleted = false,
                        sessionRemoved = false,
                    )
                }

                val notificationCleared = runCatching {
                    VideoDownloadWorker.cancelNotification(appContext, latest.id)
                }.isSuccess
                
                com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "FILE_DELETE_REQUESTED", candidateId = latest.id)
                val outputDeleted = runCatching {
                    listOfNotNull(latest.outputUri, latest.subtitleUri).all {
                        deleteOutput(appContext, Uri.parse(it))
                    }
                }.getOrDefault(false)
                val temporaryDeleted = runCatching {
                    workingDirectory(appContext, latest.id).let {
                        !it.exists() || it.deleteRecursively()
                    }
                }.getOrDefault(false)
                com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "FILE_DELETE_RESULT", candidateId = latest.id, reason = "outputDeleted: $outputDeleted, temporaryDeleted: $temporaryDeleted")

                val sessionRemoved = runCatching {
                    SessionHeaderStore(appContext).remove(latest.id)
                }.isSuccess
                
                com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "DB_DELETE_REQUESTED", candidateId = latest.id)
                val recordRemoved = store.remove(latest.id)
                com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "DB_DELETE_RESULT", candidateId = latest.id, reason = "recordRemoved: $recordRemoved")
                
                if (!recordRemoved) {
                    store.update(latest.id) {
                        it.copy(
                            state = DownloadState.FAILED,
                            errorCode = DownloadErrorCode.FILE_IO,
                            errorMessage = "İndirme veritabanından silinemedi",
                        )
                    }
                    com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "DELETE_FAILED", candidateId = latest.id)
                } else {
                    com.sirketadi.videocep.browser.DebugLogger.logEvent(stage = "DELETE_FINISHED", candidateId = latest.id)
                }
                DeleteResult(
                    recordRemoved, true, notificationCleared, outputDeleted,
                    temporaryDeleted, sessionRemoved,
                )
            }
        }

    private fun cancelWorkAndAwait(context: Context, record: DownloadRecord): Boolean =
        runCatching {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(uniqueWorkName(record.id))
            record.workId.toUuidOrNull()?.let { workManager.cancelWorkById(it) }
            workManager.cancelAllWorkByTag(VideoDownloadWorker.DOWNLOAD_ID_TAG_PREFIX + record.id)
            true
        }.getOrDefault(false)

    private fun migrateLegacyTemporaryFiles(context: Context, downloadId: String) {
        listOf(
            File(context.cacheDir, "$downloadId.part") to temporaryFile(context, downloadId),
            File(context.cacheDir, "$downloadId.subtitle") to
                subtitleTemporaryFile(context, downloadId),
        ).forEach { (legacy, target) ->
            if (legacy.isFile && !target.exists()) {
                if (!legacy.renameTo(target)) {
                    legacy.copyTo(target, overwrite = false)
                    legacy.delete()
                }
            }
        }
    }

    internal fun workingDirectory(context: Context, downloadId: String) =
        File(context.noBackupFilesDir, "downloads/$downloadId").apply { mkdirs() }

    internal fun temporaryFile(context: Context, downloadId: String) =
        File(workingDirectory(context, downloadId), "media.part")

    internal fun subtitleTemporaryFile(context: Context, downloadId: String) =
        File(workingDirectory(context, downloadId), "subtitle.part")

    internal fun createSubtitleFileName(videoFileName: String, subtitle: MediaSubtitle): String {
        val baseName = videoFileName.substringBeforeLast('.', videoFileName)
        val language = subtitle.language
            ?.lowercase()
            ?.replace(UNSAFE_SUBTITLE_SUFFIX, "")
            ?.takeIf(String::isNotBlank)
            ?: "subtitle"
        val extension = if (
            subtitle.mimeType.equals("application/x-subrip", ignoreCase = true) ||
            subtitle.url.substringBefore('?').endsWith(".srt", ignoreCase = true)
        ) "srt" else "vtt"
        return "$baseName.$language.$extension"
    }

    private fun enqueueRecord(
        context: Context,
        record: DownloadRecord,
        requestId: UUID = UUID.randomUUID(),
    ): UUID {
        val generation = record.generation + 1
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(requiredNetworkType(record.wifiOnly))
            .build()
        val request = OneTimeWorkRequestBuilder<VideoDownloadWorker>()
            .setId(requestId)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofSeconds(15))
            .setInputData(
                Data.Builder()
                    .putString(VideoDownloadWorker.KEY_DOWNLOAD_ID, record.id)
                    .putLong(VideoDownloadWorker.KEY_GENERATION, generation)
                    .build(),
            )
            .addTag(VideoDownloadWorker.DOWNLOAD_TAG)
            .addTag(VideoDownloadWorker.DOWNLOAD_ID_TAG_PREFIX + record.id)
            .addTag(VideoDownloadWorker.TITLE_TAG_PREFIX + record.fileName)
            .build()
        val store = DownloadStore(context)
        val previous = store.get(record.id)
        store.put(
            record.copy(
                workId = request.id.toString(),
                paused = false,
                state = DownloadState.QUEUED,
                generation = generation,
                errorCode = null,
                errorMessage = null,
            ),
        )
        try {
            WorkManager.getInstance(context).enqueueUniqueWork(
                uniqueWorkName(record.id),
                ExistingWorkPolicy.REPLACE,
                request,
            )
        } catch (error: Exception) {
            // Keep Room and WorkManager ownership consistent. A QUEUED record must
            // never reference a request that was not accepted by WorkManager.
            if (previous == null) {
                store.remove(record.id)
            } else {
                store.put(previous)
            }
            throw error
        }
        return request.id
    }

    internal fun createFileName(variant: MediaVariant): String {
        val suffix = when (variant.kind) {
            MediaKind.HLS, MediaKind.DASH -> "mp4"
            else -> variant.url.substringBefore('?').substringAfterLast('.', "mp4")
                .lowercase().takeIf(ALLOWED_EXTENSIONS::contains) ?: "mp4"
        }
        val quality = variant.height?.let { "_" + it + "p" }.orEmpty()
        val title = variant.mediaTitle
            ?.replace(INVALID_FILE_NAME_CHARS, " ")
            ?.replace(WHITESPACE, " ")
            ?.trim(' ', '.')
            ?.take(MAX_FILE_TITLE_LENGTH)
            ?.takeIf(String::isNotBlank)
            ?: "VideoCep_" + System.currentTimeMillis()
        val includesQuality = variant.height?.let { height ->
            Regex("(^|[^0-9])" + height + "p([^0-9]|$)", RegexOption.IGNORE_CASE)
                .containsMatchIn(title)
        } ?: true
        return title + (if (includesQuality) "" else quality) + "." + suffix
    }

    internal fun requiredNetworkType(wifiOnly: Boolean): NetworkType =
        if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

    private fun outputMimeType(variant: MediaVariant): String = when (variant.kind) {
        MediaKind.HLS, MediaKind.DASH -> "video/mp4"
        else -> when {
            variant.mimeType?.startsWith("video/") == true -> variant.mimeType
            variant.mimeType?.startsWith("audio/") == true -> variant.mimeType
            else -> null
        } ?: "video/mp4"
    }

    private fun String.toUuidOrNull(): UUID? = runCatching(UUID::fromString).getOrNull()

    private fun outputExists(context: Context, uri: Uri): Boolean = runCatching {
        if (uri.scheme == "file") {
            uri.path?.let(::File)?.isFile == true
        } else {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } == true
        }
    }.getOrDefault(false)

    private fun deleteOutput(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: return false
            return !file.exists() || file.delete()
        }
        return context.contentResolver.delete(uri, null, null) > 0
    }

    private fun uniqueWorkName(downloadId: String) = "videocep-download-$downloadId"

    private val INVALID_FILE_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val WHITESPACE = Regex("\\s+")
    private val UNSAFE_SUBTITLE_SUFFIX = Regex("[^a-z0-9_-]")
    private val ALLOWED_EXTENSIONS = setOf(
        "aac", "m4a", "m4v", "mkv", "mov", "mp3", "mp4", "ogg", "wav", "webm",
    )
    private const val MAX_FILE_TITLE_LENGTH = 100
}

data class DeleteResult(
    val recordRemoved: Boolean,
    val workCancelled: Boolean,
    val notificationCleared: Boolean,
    val outputDeleted: Boolean,
    val temporaryDeleted: Boolean,
    val sessionRemoved: Boolean,
) {
    val successful: Boolean
        get() = recordRemoved && workCancelled && notificationCleared && outputDeleted &&
            temporaryDeleted && sessionRemoved
}
