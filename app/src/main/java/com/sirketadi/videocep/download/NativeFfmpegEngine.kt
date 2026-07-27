package com.sirketadi.videocep.download

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object NativeFfmpegEngine {
    suspend fun remux(
        inputUrl: String,
        headers: Map<String, String>,
        output: File,
        onProgress: (downloadedBytes: Long, mediaTimeMillis: Long) -> Unit = { _, _ -> },
    ) {
        execute(
            arguments = NativeFfmpegCommandBuilder.remux(
                inputUrl = inputUrl,
                headers = headers,
                outputPath = output.absolutePath,
            ),
            output = output,
            onProgress = onProgress,
        )
    }

    suspend fun merge(
        videoUrl: String,
        videoHeaders: Map<String, String>,
        audioUrl: String,
        audioHeaders: Map<String, String>,
        output: File,
        onProgress: (downloadedBytes: Long, mediaTimeMillis: Long) -> Unit = { _, _ -> },
    ) {
        execute(
            arguments = NativeFfmpegCommandBuilder.merge(
                videoUrl = videoUrl,
                videoHeaders = videoHeaders,
                audioUrl = audioUrl,
                audioHeaders = audioHeaders,
                outputPath = output.absolutePath,
            ),
            output = output,
            onProgress = onProgress,
        )
    }

    private suspend fun execute(
        arguments: Array<String>,
        output: File,
        onProgress: (downloadedBytes: Long, mediaTimeMillis: Long) -> Unit,
    ) {
        output.delete()
        suspendCancellableCoroutine { continuation ->
            var activeSession: FFmpegSession? = null
            activeSession = FFmpegKit.executeWithArgumentsAsync(
                arguments,
                { session ->
                    if (!continuation.isActive) return@executeWithArgumentsAsync
                    val returnCode = session.returnCode
                    if (ReturnCode.isSuccess(returnCode) && output.isFile && output.length() > 0L) {
                        continuation.resume(Unit)
                    } else {
                        output.delete()
                        continuation.resumeWithException(
                            IllegalStateException(
                                "Native FFmpeg remux başarısız: ${returnCode?.value ?: "unknown"}",
                            ),
                        )
                    }
                },
                {},
                { statistics ->
                    onProgress(output.length(), statistics.time.toLong().coerceAtLeast(0L))
                },
            )
            continuation.invokeOnCancellation {
                activeSession?.cancel()
                output.delete()
            }
        }
    }
}
