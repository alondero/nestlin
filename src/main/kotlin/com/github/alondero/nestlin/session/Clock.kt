package com.github.alondero.nestlin.session

interface Clock {
    fun nowNanos(): Long

    fun sleepNanos(nanos: Long)
}

object SystemClock : Clock {
    override fun nowNanos(): Long = System.nanoTime()
    override fun sleepNanos(nanos: Long) {
        if (nanos <= 0) return
        try {
            Thread.sleep(nanos / 1_000_000, (nanos % 1_000_000).toInt())
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}

class FakeClock(
    var now: Long = 0L,
) : Clock {
    private var totalAdvanced: Long = 0L
    val recordedSleeps: MutableList<Long> = mutableListOf()

    override fun nowNanos(): Long = now + totalAdvanced

    override fun sleepNanos(nanos: Long) {
        if (nanos <= 0) return
        recordedSleeps += nanos
    }

    fun advanceBy(nanos: Long) {
        totalAdvanced += nanos
    }

    fun resetRecordedSleeps() {
        recordedSleeps.clear()
    }
}
