package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.Region
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class RunLoopTest {

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    fun `stop called from another thread terminates start`() {
        val nes = Nestlin()
        nes.config.speedThrottlingEnabled = false
        val rewind = buildSilentRewind(nes)
        val clock = FakeClock()
        val loop = RunLoop(nes, nes.config, { rewind }, clock)

        val thread = Thread({ loop.start() }, "runloop-test")
        thread.isDaemon = true
        thread.start()
        Thread.sleep(50)
        loop.stop()
        thread.join(2_000)

        assertTrue(!thread.isAlive, "RunLoop.start() did not terminate within 2s of stop()")
        assertTrue(nes.ppu.ticksElapsed > 0, "Loop should have ticked PPU at least once")
        assertTrue(!nes.apu.outputMuted, "Stop should defensively unmute audio")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    fun `throttle records sleeps via injected clock without touching real Thread sleep`() {
        val nes = Nestlin()
        nes.config.speedThrottlingEnabled = true
        val rewind = buildSilentRewind(nes)
        val clock = FakeClock(now = 1_000_000_000L)
        val loop = RunLoop(nes, nes.config, { rewind }, clock)

        val thread = Thread({ loop.start() }, "runloop-throttle-test")
        thread.isDaemon = true
        thread.start()

        Thread.sleep(100)
        loop.stop()
        thread.join(2_000)

        assertTrue(clock.recordedSleeps.isNotEmpty(),
            "With throttling on, the loop should have recorded at least one sleep")
        assertTrue(clock.recordedSleeps.all { it >= 100_000L },
            "Throttle sleeps should respect MIN_SLEEP_NANOS, got ${clock.recordedSleeps}")
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    fun `paused loop sleeps the pause tick each iteration and advances no cycles`() {
        val nes = Nestlin()
        nes.config.speedThrottlingEnabled = false
        nes.config.paused = true
        val rewind = buildSilentRewind(nes)
        val clock = FakeClock()
        val loop = RunLoop(nes, nes.config, { rewind }, clock)

        val startTicks = nes.ppu.ticksElapsed
        val thread = Thread({ loop.start() }, "runloop-paused-test")
        thread.isDaemon = true
        thread.start()
        Thread.sleep(50)
        loop.stop()
        thread.join(2_000)

        assertTrue(nes.ppu.ticksElapsed == startTicks,
            "Paused loop should not advance PPU (started at $startTicks, ended at ${nes.ppu.ticksElapsed})")
        assertTrue(clock.recordedSleeps.all { it == 10_000_000L },
            "Pause path should record 10ms sleeps, got ${clock.recordedSleeps}")
    }

    @Test
    fun `region-derived throttle nanos per tick matches region cpuCyclesPerFrame math`() {
        val region = Region.NTSC
        val rc = RegionConfig(region)
        val nanosPerTick = rc.targetFrameTimeNanos / region.cpuCyclesPerFrame
        assertTrue(nanosPerTick in 500L..600L,
            "Expected ~558 ns/tick for NTSC, got $nanosPerTick")
        val palRegion = Region.PAL
        val palNanosPerTick = RegionConfig(palRegion).targetFrameTimeNanos / palRegion.cpuCyclesPerFrame
        assertTrue(palNanosPerTick in 550L..650L,
            "Expected ~601 ns/tick for PAL, got $palNanosPerTick")
    }

    private fun buildSilentRewind(nes: Nestlin): RewindStateMachine {
        nes.config.rewindEnabled = false
        return RewindStateMachine(
            buffer = nes.rewindBuffer,
            saveState = { ByteArray(0) },
            loadState = { },
            renderOneFrame = { },
            setMuted = { nes.apu.outputMuted = it },
            paceFrame = { },
            park = { },
            isGameLoaded = { true },
            isEnabled = { false },
        )
    }

    @Suppress("unused")
    private val unusedCounter = AtomicLong(0)
}
