package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RaLatencyTrackerTest {

    @Test
    fun `empty tracker reports zero samples and zero p95`() {
        val t = RaLatencyTracker()
        assertEquals(0, t.samplesConsumed())
        assertEquals(0L, t.p95Nanos())
    }

    @Test
    fun `record clamps negative input to zero`() {
        val t = RaLatencyTracker()
        t.record(-1L)
        t.record(-100L)
        assertEquals(2, t.samplesConsumed())
        assertEquals(0L, t.p95Nanos())
    }

    @Test
    fun `p95 of all-equal samples equals that value`() {
        val t = RaLatencyTracker(capacity = 8)
        repeat(8) { t.record(500L) }
        assertEquals(500L, t.p95Nanos())
    }

    @Test
    fun `p95 of 1024 samples with one outlier returns the high percentile`() {
        val t = RaLatencyTracker()
        repeat(1023) { t.record(100L) }
        t.record(100_000L)
        assertEquals(100L, t.p95Nanos())
    }

    @Test
    fun `budgetBreaches counts samples strictly greater than the budget`() {
        val t = RaLatencyTracker(capacity = 4)
        t.record(500L)
        t.record(1_000L)
        t.record(1_500L)
        t.record(2_000L)
        assertEquals(2, t.budgetBreaches(1_000L))
    }

    @Test
    fun `p95 of full ring is monotonic across pushes that grow all samples`() {
        val t = RaLatencyTracker(capacity = 4)
        repeat(10) { t.record(it.toLong()) }
        assertEquals(4, t.samplesConsumed())
        assertEquals(9L, t.p95Nanos())
    }

    @Test
    fun `issue 270 budget assertion holds for a well-behaved workload`() {
        val t = RaLatencyTracker()
        repeat(1024) { t.record(800_000L) }
        assertTrue(t.budgetBreaches(RaLatencyTracker.DEFAULT_BUDGET_NANOS) == 0,
            "1024 samples at 800 µs each must NOT breach the 1 ms budget")
        assertEquals(800_000L, t.p95Nanos())
    }

    @Test
    fun `reset clears every sample and the head pointer`() {
        val t = RaLatencyTracker(capacity = 4)
        repeat(4) { t.record(100L) }
        assertEquals(4, t.samplesConsumed())
        t.reset()
        assertEquals(0, t.samplesConsumed())
        assertEquals(0L, t.p95Nanos())
    }

    @Test
    fun `capacity zero is rejected`() {
        try {
            RaLatencyTracker(capacity = 0)
            assertTrue(false, "Should have thrown IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
        }
    }

    @Test
    fun `1ms budget default matches the issue AC`() {
        assertEquals(1_000_000L, RaLatencyTracker.DEFAULT_BUDGET_NANOS)
    }
}