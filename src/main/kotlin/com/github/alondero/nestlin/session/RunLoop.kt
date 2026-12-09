package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.EmulatorConfig
import com.github.alondero.nestlin.Nestlin

class RunLoop(
    private val nestlin: Nestlin,
    val config: EmulatorConfig,
    private val rewindProvider: () -> RewindStateMachine,
    private val clock: Clock = SystemClock,
) {

    private val rewind: RewindStateMachine by lazy { rewindProvider() }

    @Volatile
    private var running = false

    private var nextSyncDeadlineNanos: Long = 0
    private var ticksSinceLastSync: Int = 0

    val isRunning: Boolean get() = running

    fun start() {
        running = true
        nextSyncDeadlineNanos = clock.nowNanos()
        ticksSinceLastSync = 0

        try {
            while (running) {
                if (config.paused) {
                    clock.sleepNanos(PAUSE_TICK_NANOS)
                    nextSyncDeadlineNanos = clock.nowNanos()
                    ticksSinceLastSync = 0
                    continue
                }
                when (rewind.tick()) {
                    RewindStateMachine.TickAction.STEP_REWIND -> {
                        ticksSinceLastSync = 0
                        nextSyncDeadlineNanos = clock.nowNanos()
                    }
                    RewindStateMachine.TickAction.STEP_NORMAL -> {
                        nestlin.stepCpuCycle()
                        ticksSinceLastSync++
                        if (ticksSinceLastSync >= TICKS_PER_SYNC_CHUNK) {
                            ticksSinceLastSync = 0
                            syncToWallClock()
                        }
                    }
                    RewindStateMachine.TickAction.NOOP -> {  }
                }
            }
        } finally {
            nestlin.cpu.dumpUndocumentedOpcodes()
        }
    }

    fun stop() {
        running = false
        nestlin.apu.outputMuted = false
    }

    private fun syncToWallClock() {
        if (!config.speedThrottlingEnabled) return

        val region = nestlin.regionConfig.region
        val nanosPerTick = nestlin.regionConfig.targetFrameTimeNanos / region.cpuCyclesPerFrame
        nextSyncDeadlineNanos += TICKS_PER_SYNC_CHUNK * nanosPerTick

        val now = clock.nowNanos()
        val ahead = nextSyncDeadlineNanos - now

        if (ahead > MIN_SLEEP_NANOS) {
            clock.sleepNanos(ahead)
        } else if (-ahead > MAX_DRIFT_NANOS) {
            nextSyncDeadlineNanos = now
        }
    }

    companion object {
        private const val TICKS_PER_SYNC_CHUNK = 1789
        private const val MIN_SLEEP_NANOS = 100_000L
        private const val MAX_DRIFT_NANOS = 100_000_000L
        private const val PAUSE_TICK_NANOS = 10_000_000L
    }
}
