package com.github.alondero.nestlin.session

class RaLatencyTracker(
    private val capacity: Int = DEFAULT_CAPACITY,
) {

    init {
        require(capacity > 0) { "capacity must be positive, got $capacity" }
    }

    private val samples: LongArray = LongArray(capacity)
    private var head: Int = 0
    private var populated: Int = 0

    fun record(durationNanos: Long) {
        val clamped = if (durationNanos < 0) 0L else durationNanos
        samples[head] = clamped
        head = (head + 1) % capacity
        if (populated < capacity) populated++
    }

    fun samplesConsumed(): Int = populated

    fun p95Nanos(): Long {
        if (populated == 0) return 0L
        val copy = LongArray(populated)
        if (populated < capacity) {
            System.arraycopy(samples, 0, copy, 0, populated)
        } else {
            System.arraycopy(samples, head, copy, 0, capacity - head)
            System.arraycopy(samples, 0, copy, capacity - head, head)
        }
        java.util.Arrays.sort(copy)
        val idx = ((populated.toLong() * 95L + 99L) / 100L).toInt() - 1
        val safeIdx = idx.coerceIn(0, populated - 1)
        return copy[safeIdx]
    }

    fun budgetBreaches(budgetNanos: Long): Int {
        var breaches = 0
        for (i in 0 until populated) {
            if (samples[i] > budgetNanos) breaches++
        }
        return breaches
    }

    fun reset() {
        java.util.Arrays.fill(samples, 0L)
        head = 0
        populated = 0
    }

    companion object {
        const val DEFAULT_CAPACITY = 1024

        const val DEFAULT_BUDGET_NANOS = 1_000_000L
    }
}