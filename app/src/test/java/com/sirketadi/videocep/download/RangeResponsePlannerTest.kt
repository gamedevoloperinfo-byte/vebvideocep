package com.sirketadi.videocep.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeResponsePlannerTest {
    @Test
    fun `appends when server returns requested partial range`() {
        val plan = RangeResponsePlanner.plan(1024, 206, 2048, "bytes 1024-3071/4096")

        assertTrue(plan.append)
        assertEquals(1024L, plan.initialBytes)
        assertEquals(4096L, plan.totalBytes)
    }

    @Test
    fun `restarts when server ignores range request`() {
        val plan = RangeResponsePlanner.plan(1024, 200, 4096, null)

        assertFalse(plan.append)
        assertEquals(0L, plan.initialBytes)
        assertEquals(4096L, plan.totalBytes)
    }

    @Test
    fun `accepts complete file after range not satisfiable`() {
        val plan = RangeResponsePlanner.plan(4096, 416, 0, "bytes */4096")

        assertTrue(plan.alreadyComplete)
        assertEquals(4096L, plan.totalBytes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects mismatched partial range`() {
        RangeResponsePlanner.plan(1024, 206, 2048, "bytes 0-2047/4096")
    }
}
