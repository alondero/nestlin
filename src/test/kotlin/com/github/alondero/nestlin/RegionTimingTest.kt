package com.github.alondero.nestlin

import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ppu.Ppu
import com.github.alondero.nestlin.ui.FrameListener
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*

class RegionTimingTest {

    @Test
    fun `region profiles carry the canonical NTSC and PAL constants`() {
        assertEquals(262, Region.NTSC.totalScanlines)
        assertEquals(261, Region.NTSC.preRenderScanline)
        assertEquals(30, Region.NTSC.ppuDotsPerCpuTimes10)
        assertEquals(29_781L, Region.NTSC.cpuCyclesPerFrame)

        assertEquals(312, Region.PAL.totalScanlines)
        assertEquals(311, Region.PAL.preRenderScanline)
        assertEquals(32, Region.PAL.ppuDotsPerCpuTimes10)
    }

    @Test
    fun `NTSC steps exactly 3 PPU dots per CPU cycle`() {
        val nestlin = Nestlin().apply {
            config.regionOverride = Region.NTSC
            applyRegion()
        }
        repeat(5) { nestlin.stepCpuCycle() }
        assertEquals(15L, nestlin.ppu.ticksElapsed)
    }

    @Test
    fun `PAL averages 3_2 PPU dots per CPU cycle as 3,3,3,3,4`() {
        val nestlin = Nestlin().apply {
            config.regionOverride = Region.PAL
            applyRegion()
        }
        repeat(5) { nestlin.stepCpuCycle() }
        assertEquals(16L, nestlin.ppu.ticksElapsed)
    }

    @Test
    fun `rendered NTSC frame intervals follow the scheduler phase and total 59561 CPU cycles`() {
        val intervals = cpuCycleIntervalsForRenderedFrames(Region.NTSC, 2)

        assertEquals(listOf(29_781L, 29_780L), intervals)
        assertEquals(59_561L, intervals.sum())
    }

    @Test
    fun `rendered PAL frame intervals follow the scheduler phase and total 66495 CPU cycles`() {
        val intervals = cpuCycleIntervalsForRenderedFrames(Region.PAL, 2)

        assertEquals(listOf(33_248L, 33_247L), intervals)
        assertEquals(66_495L, intervals.sum())
    }

    @Test
    fun `PAL frame has exactly 50 more scanlines worth of dots than NTSC`() {
        val ntscDots = dotsPerFrame(Region.NTSC)
        val palDots = dotsPerFrame(Region.PAL)

        val dotsPerScanline = ntscDots / Region.NTSC.totalScanlines
        assertEquals(Region.NTSC.totalScanlines.toLong() * dotsPerScanline, ntscDots)
        assertEquals(Region.PAL.totalScanlines.toLong() * dotsPerScanline, palDots)
        assertEquals((312 - 262).toLong() * dotsPerScanline, palDots - ntscDots)
    }

    @Test
    fun `manual override beats ROM auto-detection`() {
        val nestlin = Nestlin()
        nestlin.config.regionOverride = Region.PAL
        nestlin.applyRegion()
        assertEquals(Region.PAL, nestlin.currentRegion())
        assertEquals(Region.PAL.refreshRateHz, nestlin.regionConfig.targetFps, 0.0001)

        nestlin.config.regionOverride = null
        nestlin.applyRegion()
        assertEquals(Region.NTSC, nestlin.currentRegion())
    }

    private fun dotsPerFrame(region: Region): Long {
        val ppu = Ppu(Memory()).apply { this.region = region }
        var frameSeen = false
        ppu.addFrameListener(object : FrameListener {
            override fun frameUpdated(frame: Frame) { frameSeen = true }
        })
        val start = ppu.ticksElapsed
        while (!frameSeen) ppu.tick()
        return ppu.ticksElapsed - start
    }

    private fun cpuCycleIntervalsForRenderedFrames(region: Region, targetFrames: Int): List<Long> {
        val nestlin = Nestlin().apply {
            config.regionOverride = region
            applyRegion()
            memory.ppuAddressedMemory.mask.register = 0x18
        }
        val completionCycles = mutableListOf<Long>()
        var cpuCycles = 0L
        nestlin.ppu.addFrameCompletionListener { completionCycles += cpuCycles }

        while (completionCycles.size < targetFrames) {
            cpuCycles++
            nestlin.stepCpuCycle()
        }
        return completionCycles.mapIndexed { index, boundary ->
            boundary - completionCycles.getOrElse(index - 1) { 0L }
        }
    }
}
