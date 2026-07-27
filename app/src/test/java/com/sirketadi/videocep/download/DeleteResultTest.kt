package com.sirketadi.videocep.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteResultTest {
    @Test
    fun `reports success when every cleanup step completes`() {
        val result = DeleteResult(
            recordRemoved = true,
            workCancelled = true,
            notificationCleared = true,
            outputDeleted = true,
            temporaryDeleted = true,
            sessionRemoved = true,
        )

        assertTrue(result.successful)
    }

    @Test
    fun `reports partial cleanup without throwing`() {
        val result = DeleteResult(
            recordRemoved = true,
            workCancelled = true,
            notificationCleared = true,
            outputDeleted = false,
            temporaryDeleted = true,
            sessionRemoved = true,
        )

        assertFalse(result.successful)
    }

    @Test
    fun `requires the foreground notification to be cleared`() {
        val result = DeleteResult(
            recordRemoved = true,
            workCancelled = true,
            notificationCleared = false,
            outputDeleted = true,
            temporaryDeleted = true,
            sessionRemoved = true,
        )

        assertFalse(result.successful)
    }
}
