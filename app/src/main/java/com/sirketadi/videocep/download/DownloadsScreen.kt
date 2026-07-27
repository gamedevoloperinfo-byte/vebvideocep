package com.sirketadi.videocep.download

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.sirketadi.videocep.R
import com.sirketadi.videocep.player.PlayerActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale
import androidx.compose.runtime.Immutable

@Immutable
data class DownloadUiModel(
    val record: DownloadRecord,
    val progress: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speed: Long,
    val etaSeconds: Long,
    val completed: Boolean,
    val retryable: Boolean,
    val retrying: Boolean,
    val failureMessage: String?,
    val subState: String?,
    val operationInProgress: Boolean
)

@Composable
fun DownloadsScreen(
    modifier: Modifier = Modifier,
    initialDownloadId: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { DownloadStore(context) }
    val records by remember(store) { store.records }
        .collectAsState(initial = emptyList())
    val workManager = remember { WorkManager.getInstance(context) }
    
    var pendingDelete by remember { mutableStateOf<DownloadRecord?>(null) }
    val downloadListState = rememberLazyListState()
    var activeOperations by remember { mutableStateOf<Set<String>>(emptySet()) }

    SideEffect {
        RecomposeLogger.logScreen()
    }

    val setPendingDelete: (DownloadRecord) -> Unit = remember {
        { record -> pendingDelete = record }
    }

    val runDownloadOperation: (DownloadRecord, Int, suspend () -> Boolean) -> Unit = remember(context, scope) {
        { record, failureMessage, operation ->
            if (record.id !in activeOperations) {
                activeOperations = activeOperations + record.id
                scope.launch {
                    try {
                        if (!operation()) {
                            Toast.makeText(context, failureMessage, Toast.LENGTH_LONG).show()
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        Toast.makeText(context, failureMessage, Toast.LENGTH_LONG).show()
                    } finally {
                        activeOperations = activeOperations - record.id
                    }
                }
            }
        }
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("İndirmeler", "Yerel Videolar")

    LaunchedEffect(initialDownloadId, records) {
        val index = records.indexOfFirst { it.id == initialDownloadId }
        if (index >= 0) {
            selectedTabIndex = 0
            downloadListState.animateScrollToItem(index)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = { Text(title) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        
        if (selectedTabIndex == 0) {
            if (records.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.empty_downloads))
                }
            } else {
                LazyColumn(
                    state = downloadListState,
                    modifier = Modifier.fillMaxSize().weight(1f).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(records, key = { it.id }) { record ->
                        DownloadCardWrapper(
                            record = record,
                            workManager = workManager,
                            context = context,
                            runDownloadOperation = runDownloadOperation,
                            setPendingDelete = setPendingDelete,
                            isActiveOperation = record.id in activeOperations,
                            isHighlighted = record.id == initialDownloadId,
                        )
                    }
                }
            }
        } else {
            LocalVideosTab()
        }
    }

    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_download)) },
            text = { Text(stringResource(R.string.delete_download_confirmation)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        runDownloadOperation(record, R.string.delete_download_failed) {
                            DownloadEnqueuer.delete(context, record).successful
                        }
                    },
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun DownloadCardWrapper(
    record: DownloadRecord,
    workManager: WorkManager,
    context: Context,
    runDownloadOperation: (DownloadRecord, Int, suspend () -> Boolean) -> Unit,
    setPendingDelete: (DownloadRecord) -> Unit,
    isActiveOperation: Boolean,
    isHighlighted: Boolean,
) {
    val workInfoLiveData = remember(record.workId, workManager) {
        val workId = runCatching { java.util.UUID.fromString(record.workId) }.getOrNull()
        workId?.let(workManager::getWorkInfoByIdLiveData)
            ?: androidx.lifecycle.MutableLiveData<WorkInfo?>(null)
    }
    val workInfo by workInfoLiveData.observeAsState()

    val progressData = workInfo?.progress
    val completed = record.outputUri != null || workInfo?.state == WorkInfo.State.SUCCEEDED
    val retryable = workInfo?.state == WorkInfo.State.FAILED || workInfo?.state == WorkInfo.State.CANCELLED
    val retrying = workInfo?.state == WorkInfo.State.ENQUEUED &&
        (workInfo?.runAttemptCount ?: 0) > 0
    val failureMessage = workInfo?.outputData?.getString(VideoDownloadWorker.KEY_ERROR)
    val subState = progressData?.getString(VideoDownloadWorker.KEY_SUB_STATE)

    val progress = progressData?.getInt(VideoDownloadWorker.KEY_PROGRESS, -1) ?: -1
    val downloadedBytes = progressData?.getLong(VideoDownloadWorker.KEY_BYTES_DOWNLOADED, 0L) ?: 0L
    val totalBytes = progressData?.getLong(VideoDownloadWorker.KEY_TOTAL_BYTES, -1L) ?: -1L
    val speed = progressData?.getLong(VideoDownloadWorker.KEY_SPEED_BPS, 0L) ?: 0L
    val etaSeconds = progressData?.getLong(VideoDownloadWorker.KEY_ETA_SECONDS, -1L) ?: -1L

    val model = remember(
        record, progress, downloadedBytes, totalBytes, speed, etaSeconds,
        completed, retryable, retrying, failureMessage, subState, isActiveOperation
    ) {
        DownloadUiModel(
            record = record,
            progress = progress,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            speed = speed,
            etaSeconds = etaSeconds,
            completed = completed,
            retryable = retryable,
            retrying = retrying,
            failureMessage = failureMessage,
            subState = subState,
            operationInProgress = isActiveOperation
        )
    }

    DownloadCard(
        model = model,
        onPause = {
            runDownloadOperation(model.record, R.string.download_action_failed) {
                DownloadEnqueuer.pause(context, model.record)
            }
        },
        onResume = {
            runDownloadOperation(model.record, R.string.download_action_failed) {
                DownloadEnqueuer.resume(context, model.record) != null
            }
        },
        onDelete = { setPendingDelete(model.record) },
        onOpenSource = {
            SessionHeaderStore(context).get(model.record.id)?.sourcePageUrl?.let { url ->
                context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
            }
        },
        isHighlighted = isHighlighted,
        onOpen = {
            model.record.outputUri?.let { uri ->
                context.startActivity(
                    Intent(context, PlayerActivity::class.java)
                        .putExtra(PlayerActivity.EXTRA_MEDIA_URI, uri)
                        .putExtra(PlayerActivity.EXTRA_SUBTITLE_URI, model.record.subtitleUri)
                        .putExtra(PlayerActivity.EXTRA_SUBTITLE_MIME_TYPE, model.record.subtitleMimeType)
                        .putExtra(PlayerActivity.EXTRA_SUBTITLE_LANGUAGE, model.record.subtitleLanguage)
                        .putExtra(PlayerActivity.EXTRA_SUBTITLE_LABEL, model.record.subtitleLabel)
                )
            }
        }
    )
}

@Composable
private fun DownloadCard(
    model: DownloadUiModel,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    onOpenSource: () -> Unit,
    isHighlighted: Boolean,
    onOpen: () -> Unit,
) {
    SideEffect {
        RecomposeLogger.logCard(model.record.id)
    }
    
    val record = model.record
    val stateText = when {
        model.completed -> stringResource(R.string.download_completed)
        record.state == DownloadState.FETCHING_METADATA -> stringResource(R.string.download_waiting_for_session)
        record.state == DownloadState.MERGING -> stringResource(R.string.download_finalizing)
        record.state == DownloadState.PREPARING -> "Kaynak doğrulanıyor"
        record.paused -> stringResource(R.string.download_paused)
        record.state == DownloadState.DOWNLOADING -> model.subState ?: stringResource(R.string.download_running)
        model.retryable -> stringResource(R.string.download_failed)
        model.retrying -> stringResource(R.string.download_retrying)
        record.wifiOnly -> stringResource(R.string.download_waiting_for_wifi)
        record.state == DownloadState.QUEUED -> "Kuyrukta"
        else -> "Hazırlanıyor"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            if (isHighlighted) 2.dp else 1.dp,
            if (isHighlighted) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    record.fileName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when {
                        model.completed -> MaterialTheme.colorScheme.primaryContainer
                        model.retryable -> MaterialTheme.colorScheme.errorContainer
                        record.paused -> MaterialTheme.colorScheme.surfaceVariant
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = when {
                        model.completed -> MaterialTheme.colorScheme.onPrimaryContainer
                        model.retryable -> MaterialTheme.colorScheme.onErrorContainer
                        record.paused -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                    }

                ) {
                    Text(
                        text = stateText,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (model.retryable && !model.failureMessage.isNullOrBlank()) {
                Text(
                    model.failureMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3
                )
            }

            when {
                record.subtitleUri != null -> Text(
                    stringResource(
                        R.string.subtitle_saved,
                        record.subtitleLabel ?: stringResource(R.string.subtitle),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                model.completed && record.subtitleError != null -> Text(
                    stringResource(
                        R.string.subtitle_failed,
                        record.subtitleLabel ?: stringResource(R.string.subtitle),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (!model.completed) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (model.progress >= 0) {
                        LinearProgressIndicator(
                            progress = { model.progress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    } else if (!record.paused && !model.retryable) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (model.downloadedBytes > 0) {
                            Text(
                                downloadDetails(model.downloadedBytes, model.totalBytes, model.speed),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Spacer(Modifier.width(4.dp))
                        }
                        
                        if (!record.paused && !model.retryable && model.etaSeconds >= 0) {
                            Text(
                                remainingTimeText(model.etaSeconds),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    model.completed -> IconButton(onClick = onOpen, enabled = !model.operationInProgress) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.open), tint = MaterialTheme.colorScheme.primary)
                    }
                    record.state == DownloadState.FETCHING_METADATA ->
                        IconButton(onClick = onOpenSource, enabled = !model.operationInProgress) {
                            Icon(Icons.Default.Replay, contentDescription = stringResource(R.string.reauthorize), tint = MaterialTheme.colorScheme.primary)
                        }
                    record.paused -> IconButton(onClick = onResume, enabled = !model.operationInProgress) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.resume), tint = MaterialTheme.colorScheme.primary)
                    }
                    model.retryable -> IconButton(onClick = onResume, enabled = !model.operationInProgress) {
                        Icon(Icons.Default.Replay, contentDescription = stringResource(R.string.retry), tint = MaterialTheme.colorScheme.primary)
                    }
                    else -> IconButton(onClick = onPause, enabled = !model.operationInProgress) {
                        Icon(Icons.Default.Pause, contentDescription = stringResource(R.string.pause), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = onDelete, enabled = !model.operationInProgress) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun remainingTimeText(seconds: Long): String {
    val safeSeconds = seconds.coerceAtLeast(0)
    val hours = (safeSeconds / 3600).toInt()
    val minutes = ((safeSeconds % 3600) / 60).toInt()
    val remainingSeconds = (safeSeconds % 60).toInt()
    return when {
        hours > 0 -> stringResource(R.string.download_eta_hours_minutes, hours, minutes)
        minutes > 0 -> stringResource(R.string.download_eta_minutes_seconds, minutes, remainingSeconds)
        else -> stringResource(R.string.download_eta_seconds, remainingSeconds)
    }
}

private fun downloadDetails(downloadedBytes: Long, totalBytes: Long, speed: Long): String {
    val amount = if (totalBytes > 0) {
        "${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}"
    } else {
        formatBytes(downloadedBytes)
    }
    return if (speed > 0) "$amount - ${formatBytes(speed)}/s" else amount
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = -1
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024
        unitIndex += 1
    }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[unitIndex])
}

object RecomposeLogger {
    private var screenCount = 0
    private var cardCount = 0
    private var lastLogTime = System.currentTimeMillis()

    fun logScreen() {
        screenCount++
        checkAndLog()
    }

    fun logCard(id: String) {
        cardCount++
        checkAndLog()
    }

    private fun checkAndLog() {
        val now = System.currentTimeMillis()
        if (now - lastLogTime > 1000) { // Every 1 second
            com.sirketadi.videocep.browser.DebugLogger.log(
                "PERF_SUMMARY", 
                "In last 1s -> Screen recomposed: $screenCount times, Cards recomposed: $cardCount times"
            )
            screenCount = 0
            cardCount = 0
            lastLogTime = now
        }
    }
}
