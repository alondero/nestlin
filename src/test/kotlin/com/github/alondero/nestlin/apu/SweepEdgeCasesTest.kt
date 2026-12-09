package com.github.alondero.nestlin.apu

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SweepEdgeCasesTest {


    @Test
    fun `isMuting mutes when shift=0 and add-mode period exceeds 0x3FF`() {
        val s = Sweep(channelId = 1)
        s.configure(enabled = true, period = 1, negate = false, shift = 0)
        assertTrue(
            s.isMuting(currentPeriod = 0x400),
            "shift=0 add-mode at period 0x400: target 0x800 > 0x7FF, must mute",
        )
    }

    @Test
    fun `isMuting does NOT mute when shift=0 add-mode target stays in range`() {
        val s = Sweep(channelId = 1)
        s.configure(enabled = true, period = 1, negate = false, shift = 0)
        assertFalse(
            s.isMuting(currentPeriod = 0x3FF),
            "shift=0 add-mode at period 0x3FF: target 0x7FE <= 0x7FF, must NOT mute",
        )
    }

    @Test
    fun `isMuting mutes when shift=0 subtract-mode target underflows`() {
        val s = Sweep(channelId = 1)
        s.configure(enabled = true, period = 1, negate = true, shift = 0)
        assertTrue(
            s.isMuting(currentPeriod = 0x10),
            "shift=0 subtract ch1 at period 0x10: target -1, must mute",
        )
    }

    @Test
    fun `isMuting keeps existing shift-greater-than-zero behaviour`() {
        val s = Sweep(channelId = 1)
        s.configure(enabled = true, period = 1, negate = false, shift = 1)
        assertFalse(
            s.isMuting(currentPeriod = 0x100),
            "shift=1 add-mode at period 0x100: target 0x180, must NOT mute",
        )
    }


    @Test
    fun `clock writes target even when target drops below 8`() {
        val s = Sweep(channelId = 1)
        s.configure(enabled = true, period = 1, negate = false, shift = 1)
        var written: Int? = null
        s.clock(currentPeriod = 5) { written = it }
        assertEquals(
            7,
            written,
            "hardware writes target=7 even though it is below the audible threshold of 8",
        )
    }

    @Test
    fun `clock still omits write when target overflows above 0x7FF`() {
        val s = Sweep(channelId = 1)
        s.configure(enabled = true, period = 1, negate = false, shift = 1)
        var written: Int? = null
        s.clock(currentPeriod = 0x600) { written = it }
        assertNull(
            written,
            "hardware must NOT write a target that overflows above 0x7FF",
        )
    }

    @Test
    fun `clock still writes target inside the in-range window`() {
        val s = Sweep(channelId = 1)
        s.configure(enabled = true, period = 1, negate = false, shift = 2)
        var written: Int? = null
        s.clock(currentPeriod = 0x10) { written = it }
        assertEquals(0x14, written, "in-range target must write through to updatePeriod")
    }
}
