package com.sirketadi.videocep.browser

import android.content.Context
import android.util.Log
import com.sirketadi.videocep.BuildConfig
import java.io.File
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Debug-only diagnostics. Release builds never write browser or download logs
 * to storage. Diagnostic files live in the app-specific external directory and
 * are removed with the app; tokens, cookies and URL queries are redacted before
 * reaching Logcat or disk.
 */
object DebugLogger {
    private const val TAG = "VideoCep-Debug"
    @Volatile private var appContext: Context? = null
    private var isFirstLog = true

    private val logHandler: android.os.Handler? by lazy {
        if (!BuildConfig.DEBUG) return@lazy null
        try {
            val thread = android.os.HandlerThread("DebugLoggerIO").apply { start() }
            android.os.Handler(thread.looper)
        } catch (_: Throwable) {
            null
        }
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    @Synchronized
    private fun writeToFile(message: String) {
        if (!BuildConfig.DEBUG) return
        val context = appContext ?: return
        try {
            val directory = File(context.getExternalFilesDir(null), "diagnostics").apply { mkdirs() }
            val logFile = File(directory, "VideoCepDebug.log")
            if (isFirstLog) {
                val sessionHeader = "\n\n=========================================\n" +
                    "NEW SESSION: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}\n" +
                    "=========================================\n"
                logFile.appendText(sessionHeader)
                isFirstLog = false
            }
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            logFile.appendText("[$timestamp] $TAG: ${sanitize(message)}\n")
        } catch (_: Exception) {
            // Diagnostics must never affect application behavior.
        }
    }

    fun logEvent(
        stage: String,
        traceId: String? = null,
        candidateId: String? = null,
        playbackSessionId: String? = null,
        downloadId: String? = null,
        workerId: String? = null,
        url: String? = null,
        mimeType: String? = null,
        kind: MediaKind? = null,
        width: Int? = null,
        height: Int? = null,
        bandwidth: Long? = null,
        reason: String? = null,
    ) {
        if (!BuildConfig.DEBUG) return
        val sb = StringBuilder("Stage: [$stage]")
        traceId?.let { sb.append(" | TraceID: $it") }
        candidateId?.let { sb.append(" | CandID: $it") }
        playbackSessionId?.let { sb.append(" | SessID: $it") }
        downloadId?.let { sb.append(" | DownID: $it") }
        workerId?.let { sb.append(" | WorkID: $it") }
        safeUrl(url)?.let { sb.append(" | URL: $it") }
        mimeType?.let { sb.append(" | Mime: $it") }
        kind?.let { sb.append(" | Kind: $it") }
        if (width != null || height != null) sb.append(" | Res: ${width ?: "?"}x${height ?: "?"}")
        bandwidth?.let { sb.append(" | Bandwidth: $it") }
        reason?.let { sb.append(" | Note: $it") }
        emit(sb.toString(), asynchronous = false)
    }

    fun logMatch(audioId: String, videoId: String, mergedId: String) {
        if (!BuildConfig.DEBUG) return
        emit(
            "Stage: [MATCH] | Matched Audio: $audioId with Video: $videoId -> Merged ID: $mergedId",
            asynchronous = false,
        )
    }

    fun log(stage: String, message: String) {
        if (!BuildConfig.DEBUG) return
        emit("Stage: [$stage] | $message", asynchronous = false)
    }

    fun logAsync(stage: String, message: String) {
        if (!BuildConfig.DEBUG) return
        emit("Stage: [$stage] | $message", asynchronous = true)
    }

    private fun emit(message: String, asynchronous: Boolean) {
        val safe = sanitize(message)
        runCatching { Log.d(TAG, safe) }.getOrElse { println("$TAG: $safe") }
        if (asynchronous) {
            logHandler?.post { writeToFile(safe) } ?: writeToFile(safe)
        } else {
            writeToFile(safe)
        }
    }

    private fun safeUrl(value: String?): String? {
        if (value.isNullOrBlank()) return null
        return runCatching {
            val uri = URI(value)
            if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) return@runCatching "invalid_url"
            URI(uri.scheme, null, uri.host, uri.port, uri.path.orEmpty(), null, null).toString()
        }.getOrDefault("invalid_url")
    }

    private fun sanitize(value: String): String {
        var result = URL_PATTERN.replace(value) { match -> safeUrl(match.value) ?: "invalid_url" }
        result = SECRET_PATTERN.replace(result) { match -> "${match.groupValues[1]}=[REDACTED]" }
        return result.take(MAX_LOG_CHARS)
    }

    private const val MAX_LOG_CHARS = 8_000
    private val URL_PATTERN = Regex("https?://[^\\s|]+", RegexOption.IGNORE_CASE)
    private val SECRET_PATTERN = Regex(
        "(?i)(cookie|authorization|x-csrftoken|x-csrf-token|sessionid|csrftoken|x-ig-app-id|x-asbd-id)\\s*[:=]\\s*([^\\s|,;]+)",
    )
}
