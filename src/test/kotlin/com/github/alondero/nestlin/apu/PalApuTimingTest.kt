package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.Apu
import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.Region
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*

class PalApuTimingTest {

    @Test
    fun `frame counter wrap point is region-specific`() {
        val fc = FrameCounter()
        fc.mode = FrameCounter.Mode.FOUR_STEP

        fc.region = Region.NTSC
        assertEquals(29830, fc.maxCycles())
        fc.region = Region.PAL
        assertEquals(33254, fc.maxCycles())
    }

    @Test
    fun `PAL four-step quarter frame fires at the PAL first-step boundary`() {
        val fc = FrameCounter().apply { region = Region.PAL; mode = FrameCounter.Mode.FOUR_STEP }

        repeat(8312) { assertFalse(fc.tick().quarterFrame) }
        assertTrue(fc.tick().quarterFrame)
    }

    @Test
    fun `NTSC noise LFSR shifts at 4 CPU cycles apart for period index 0`() {
        assertShiftSpacing(region = Region.NTSC, periodIndex = 0, expectedSpacing = 4)
    }

    @Test
    fun `NTSC noise LFSR shifts at 64 CPU cycles apart for period index 4`() {
        assertShiftSpacing(region = Region.NTSC, periodIndex = 4, expectedSpacing = 64)
    }

    @Test
    fun `NTSC noise LFSR shifts at 4068 CPU cycles apart for period index 15`() {
        assertShiftSpacing(region = Region.NTSC, periodIndex = 15, expectedSpacing = 4068)
    }

    @Test
    fun `PAL noise LFSR shifts at 14 CPU cycles apart for period index 2`() {
        assertShiftSpacing(region = Region.PAL, periodIndex = 2, expectedSpacing = 14)
    }

    @Test
    fun `PAL noise LFSR shifts at 3778 CPU cycles apart for period index 15`() {
        assertShiftSpacing(region = Region.PAL, periodIndex = 15, expectedSpacing = 3778)
    }

    @Test
    fun `setting Apu region cascades to the frame counter`() {
        val (_, apu) = Memory.createWithApu()
        apu.region = Region.PAL
        assertEquals(33254, apu.frameCounterMaxCycles())
        assertEquals(44100.0, apu.outputSampleRateHz(), 0.0001)
    }

    private fun assertShiftSpacing(
        region: Region,
        periodIndex: Int,
        expectedSpacing: Int,
        shiftsToCapture: Int = 5,
        maxCycles: Int = expectedSpacing * (shiftsToCapture + 1) + 32
    ) {
        val (memory, apu) = Memory.createWithApu()
        apu.region = region

        memory[0x400C] = 0x0F.toByte()
        memory[0x400E] = periodIndex.toByte()
        memory[0x400F] = 0x00.toByte()
        memory[0x4015] = 0x08.toByte()

        val transitions = mutableListOf<Int>()
        var prevRegister = apu.noise.shiftRegister
        var cycles = 0
        while (transitions.size < shiftsToCapture && cycles < maxCycles) {
            apu.tick()
            cycles++
            if (apu.noise.shiftRegister != prevRegister) {
                transitions.add(cycles)
                prevRegister = apu.noise.shiftRegister
            }
        }

        assertTrue(
            transitions.size >= shiftsToCapture,
            "captured only ${transitions.size} of $shiftsToCapture expected shifts within $maxCycles cycles " +
                "(region=$region, periodIndex=$periodIndex)"
        )

        for (i in 2 until transitions.size) {
            val delta = transitions[i] - transitions[i - 1]
            assertEquals(
                expectedSpacing,
                delta,
                "shift #${i + 1} arrived $delta CPU cycles after shift #$i " +
                    "(expected $expectedSpacing). All shifts: $transitions " +
                    "(region=$region, periodIndex=$periodIndex)"
            )
        }
    }
}
