package com.sirketadi.videocep.download

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class DownloadExecutionCoordinatorTest {
    @Test
    fun `waits until running worker reports final cleanup`() = runBlocking {
        val id = UUID.randomUUID().toString()
        DownloadExecutionCoordinator.started(id)

        val waiting = async {
            DownloadExecutionCoordinator.awaitStopped(id, timeoutMillis = 1_000)
        }
        yield()

        assertFalse(waiting.isCompleted)
        DownloadExecutionCoordinator.finished(id)
        assertTrue(waiting.await())
    }

    @Test
    fun `waits for every execution with the same download id`() = runBlocking {
        val id = UUID.randomUUID().toString()
        DownloadExecutionCoordinator.started(id)
        DownloadExecutionCoordinator.started(id)

        val waiting = async {
            DownloadExecutionCoordinator.awaitStopped(id, timeoutMillis = 1_000)
        }
        yield()
        DownloadExecutionCoordinator.finished(id)

        assertFalse(waiting.isCompleted)
        DownloadExecutionCoordinator.finished(id)
        assertTrue(waiting.await())
    }
}
