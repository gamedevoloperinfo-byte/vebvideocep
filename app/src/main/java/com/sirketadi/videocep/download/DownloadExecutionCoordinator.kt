package com.sirketadi.videocep.download

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

internal object DownloadExecutionCoordinator {
    private data class Execution(
        var count: Int,
        val stopped: CompletableDeferred<Unit>,
    )

    private val monitor = Any()
    private val executions = mutableMapOf<String, Execution>()
    private data class LockState(val mutex: Mutex, var count: Int)
    private val actionLocks = mutableMapOf<String, LockState>()

    fun started(downloadId: String) = synchronized(monitor) {
        val execution = executions[downloadId]
        if (execution == null) {
            executions[downloadId] = Execution(1, CompletableDeferred())
        } else {
            execution.count += 1
        }
    }

    fun finished(downloadId: String) {
        val stopped = synchronized(monitor) {
            val execution = executions[downloadId] ?: return
            execution.count -= 1
            if (execution.count == 0) {
                executions.remove(downloadId)
                execution.stopped
            } else {
                null
            }
        }
        stopped?.complete(Unit)
    }

    suspend fun awaitStopped(
        downloadId: String,
        timeoutMillis: Long = STOP_TIMEOUT_MILLIS,
    ): Boolean {
        val stopped = synchronized(monitor) { executions[downloadId]?.stopped } ?: return true
        return withTimeoutOrNull(timeoutMillis) {
            stopped.await()
            true
        } ?: false
    }

    suspend fun <T> serialized(downloadId: String, action: suspend () -> T): T {
        val lockState = synchronized(monitor) {
            actionLocks.getOrPut(downloadId) { LockState(Mutex(), 0) }.apply { count++ }
        }
        return try {
            lockState.mutex.withLock { action() }
        } finally {
            synchronized(monitor) {
                lockState.count--
                if (lockState.count == 0) {
                    actionLocks.remove(downloadId)
                }
            }
        }
    }

    private val stateMutex = Mutex()
    private var activeSlots = 0
    private val waitChannel = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    suspend fun <T> withDownloadPermit(
        downloadId: String,
        mediaKind: com.sirketadi.videocep.browser.MediaKind?,
        getMaxSlots: () -> Int,
        action: suspend () -> T
    ): T {
        val startTime = System.currentTimeMillis()
        com.sirketadi.videocep.browser.DebugLogger.log(
            "DOWNLOAD_SLOT_REQUESTED",
            "downloadId: $downloadId | mediaKind: $mediaKind | activeSlots: $activeSlots | maxSlots: ${getMaxSlots()}"
        )

        var firstWaitLog = true

        while (true) {
            val acquired = stateMutex.withLock {
                if (activeSlots < getMaxSlots().coerceAtLeast(1)) {
                    activeSlots++
                    true
                } else false
            }

            if (acquired) {
                // If we acquired, check if there are STILL slots available. 
                // This handles cascading wake-ups if the limit was increased.
                stateMutex.withLock {
                    if (activeSlots < getMaxSlots().coerceAtLeast(1)) {
                        waitChannel.trySend(Unit)
                    }
                }

                val waitTime = System.currentTimeMillis() - startTime
                com.sirketadi.videocep.browser.DebugLogger.log(
                    "DOWNLOAD_SLOT_GRANTED",
                    "downloadId: $downloadId | waitTime: ${waitTime}ms | activeSlots: $activeSlots"
                )

                try {
                    return action()
                } finally {
                    stateMutex.withLock {
                        activeSlots--
                    }
                    waitChannel.trySend(Unit)
                    val totalDuration = System.currentTimeMillis() - startTime
                    com.sirketadi.videocep.browser.DebugLogger.log(
                        "DOWNLOAD_SLOT_RELEASED",
                        "downloadId: $downloadId | totalDuration: ${totalDuration}ms | reason: action finished | activeSlots: $activeSlots"
                    )
                }
            } else {
                if (firstWaitLog) {
                    com.sirketadi.videocep.browser.DebugLogger.log(
                        "DOWNLOAD_SLOT_WAITING",
                        "downloadId: $downloadId | activeSlots: $activeSlots | maxSlots: ${getMaxSlots()}"
                    )
                    firstWaitLog = false
                }
                
                try {
                    waitChannel.receive()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // We were waiting and got cancelled. Pass the wake-up token to someone else.
                    waitChannel.trySend(Unit)
                    val totalDuration = System.currentTimeMillis() - startTime
                    com.sirketadi.videocep.browser.DebugLogger.log(
                        "DOWNLOAD_SLOT_RELEASED",
                        "downloadId: $downloadId | totalDuration: ${totalDuration}ms | reason: cancelled while waiting | activeSlots: $activeSlots"
                    )
                    throw e
                }
            }
        }
    }


    private const val STOP_TIMEOUT_MILLIS = 20_000L
}
