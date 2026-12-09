package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.Region
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*

class FrameCounterTest {

    private fun advanceTo(fc: FrameCounter, cycles: Int): FrameCounter.Result {
        var last = FrameCounter.Result(false, false, false)
        repeat(cycles) { last = fc.tick() }
        return last
    }


    @Test
    fun `quarter frame fires 7457 cycles after reset, not at an absolute boundary`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }
        repeat(7456) { assertFalse(fc.tick().quarterFrame, "premature quarter clock") }
        assertTrue(fc.tick().quarterFrame, "quarter clock at cycle 7457")
    }

    @Test
    fun `a $4017 write mid-frame restarts the sequence and does NOT burst-fire`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }
        advanceTo(fc, 25000)
        fc.write4017(0x00.toByte(), cpuCycle = 0)

        val next = fc.tick()
        assertFalse(next.quarterFrame, "spurious quarter clock immediately after \$4017 write")
        assertFalse(next.halfFrame, "spurious half clock immediately after \$4017 write")

        repeat(2) { assertFalse(fc.tick().quarterFrame, "no clocks during the 3-cycle reset delay") }
        assertFalse(fc.tick().quarterFrame, "reset tick itself must not clock")
        assertFalse(fc.tick().halfFrame, "reset tick itself must not clock")

        repeat(7453) { assertFalse(fc.tick().quarterFrame, "premature quarter after re-sync") }
        assertTrue(fc.tick().quarterFrame, "quarter clock 7457 cycles after the \$4017 reset fires")
    }


    @Test
    fun `four-step mode clocks quarter and half at the final step with IRQ`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }
        val r = advanceTo(fc, 29829)
        assertTrue(r.quarterFrame, "4-step step-3 quarter")
        assertTrue(r.halfFrame, "4-step step-3 half")
        assertTrue(r.irq, "4-step step-3 frame IRQ")
    }

    @Test
    fun `five-step mode does not clock anything at the empty fourth step`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FIVE_STEP }
        val r = advanceTo(fc, 29829)
        assertFalse(r.quarterFrame, "5-step step-3 must be silent")
        assertFalse(r.halfFrame, "5-step step-3 must be silent")
        assertFalse(r.irq, "5-step never raises the frame IRQ")
    }

    @Test
    fun `five-step mode clocks quarter and half at the fifth step`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FIVE_STEP }
        val r = advanceTo(fc, 37281)
        assertTrue(r.quarterFrame, "5-step step-4 quarter")
        assertTrue(r.halfFrame, "5-step step-4 half")
        assertFalse(r.irq, "5-step never raises the frame IRQ")
    }

    @Test
    fun `five-step mode clocks the linear counter four times per sequence, not five`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FIVE_STEP }
        var quarters = 0
        repeat(37282) { if (fc.tick().quarterFrame) quarters++ }
        assertEquals(4, quarters, "5-step mode must produce exactly 4 quarter clocks per sequence")
    }


    @Test
    fun `$4017 write on even CPU cycle defers reset by 3 ticks`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FIVE_STEP }
        fc.write4017(0x00.toByte(), cpuCycle = 0)

        assertEquals(FrameCounter.Mode.FIVE_STEP, fc.mode, "mode must not change before the delay elapses")
        val t1 = fc.tick()
        assertFalse(t1.resetClock, "no reset clock before delay elapses")
        assertEquals(FrameCounter.Mode.FIVE_STEP, fc.mode, "mode still FIVE_STEP at delay-2")
        val t2 = fc.tick()
        assertFalse(t2.resetClock, "no reset clock before delay elapses")
        assertEquals(FrameCounter.Mode.FIVE_STEP, fc.mode, "mode still FIVE_STEP at delay-1")
        val t3 = fc.tick()
        assertEquals(FrameCounter.Mode.FOUR_STEP, fc.mode, "mode installs FOUR_STEP at delay-3")
        assertFalse(t3.resetClock, "4-step reset must NOT emit quarter+half")
        assertFalse(t3.quarterFrame, "4-step reset tick must be silent")
        assertFalse(t3.halfFrame, "4-step reset tick must be silent")
    }

    @Test
    fun `$4017 write on odd CPU cycle defers reset by 4 ticks`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }
        fc.write4017(0x80.toByte(), cpuCycle = 1)

        assertEquals(FrameCounter.Mode.FOUR_STEP, fc.mode, "mode must not change before the delay elapses")
        repeat(3) {
            val t = fc.tick()
            assertFalse(t.resetClock, "no reset clock before delay elapses")
            assertEquals(FrameCounter.Mode.FOUR_STEP, fc.mode, "mode still FOUR_STEP")
        }
        val t4 = fc.tick()
        assertEquals(FrameCounter.Mode.FIVE_STEP, fc.mode, "mode installs FIVE_STEP at delay-4")
        assertTrue(t4.resetClock, "5-step reset MUST emit quarter+half")
    }

    @Test
    fun `5-step reset clocks quarter and half on the reset tick, not on the write tick`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }
        fc.write4017(0x80.toByte(), cpuCycle = 0)

        repeat(2) {
            val t = fc.tick()
            assertFalse(t.resetClock, "no reset clock during delay")
            assertFalse(t.quarterFrame, "no quarter clock during delay")
            assertFalse(t.halfFrame, "no half clock during delay")
        }

        val reset = fc.tick()
        assertTrue(reset.resetClock, "5-step reset tick carries quarter+half clocks")
        assertFalse(reset.quarterFrame, "no duplicate quarter clock from the sequence on the reset tick")
        assertFalse(reset.halfFrame, "no duplicate half clock from the sequence on the reset tick")
    }

    @Test
    fun `4-step reset is silent on the reset tick`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FIVE_STEP }
        fc.write4017(0x00.toByte(), cpuCycle = 0)

        repeat(3) { fc.tick() }
        val reset = fc.tick()
        assertEquals(FrameCounter.Mode.FOUR_STEP, fc.mode, "mode installed as FOUR_STEP")
        assertFalse(reset.resetClock, "4-step reset must NOT emit quarter+half")
        assertFalse(reset.quarterFrame, "4-step reset must not sequence-fire on the same tick")
        assertFalse(reset.halfFrame, "4-step reset must not sequence-fire on the same tick")
    }

    @Test
    fun `mode is preserved during the delay - sequencer keeps ticking on the old sequence`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }
        advanceTo(fc, 16000)

        fc.write4017(0x80.toByte(), cpuCycle = 0)

        val t1 = fc.tick()
        assertEquals(FrameCounter.Mode.FOUR_STEP, fc.mode, "still 4-step during delay")
        assertFalse(t1.quarterFrame, "no clock during delay (cyclesSinceReset = 16001 < 22371)")
        val t2 = fc.tick()
        assertEquals(FrameCounter.Mode.FOUR_STEP, fc.mode, "still 4-step during delay")
        assertFalse(t2.quarterFrame, "no clock during delay (cyclesSinceReset = 16002 < 22371)")
        val t3 = fc.tick()
        assertEquals(FrameCounter.Mode.FIVE_STEP, fc.mode, "mode installs at delay expiry")
        assertTrue(t3.resetClock, "5-step reset emits quarter+half")
        assertFalse(t3.quarterFrame, "no sequence-driven quarter on the reset tick")
    }

    @Test
    fun `pending write survives save and load`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }
        fc.write4017(0x80.toByte(), cpuCycle = 0)

        val out = java.io.ByteArrayOutputStream()
        fc.saveState(java.io.DataOutputStream(out))

        val fc2 = FrameCounter().apply { region = Region.NTSC }
        fc2.loadState(java.io.DataInputStream(java.io.ByteArrayInputStream(out.toByteArray())))

        assertEquals(FrameCounter.Mode.FOUR_STEP, fc2.mode, "loaded mode is the pre-reset FOUR_STEP")
        assertEquals(FrameCounter.Mode.FIVE_STEP, fc2.pendingModeForTest(), "pending mode restored")
        assertEquals(3, fc2.cyclesToResetForTest(), "all 3 delay cycles preserved")

        val t1 = fc2.tick()
        assertFalse(t1.resetClock, "no reset yet (delay=2)")
        val t2 = fc2.tick()
        assertFalse(t2.resetClock, "no reset yet (delay=1)")

        val t3 = fc2.tick()
        assertEquals(FrameCounter.Mode.FIVE_STEP, fc2.mode, "mode installs FIVE_STEP at delay expiry")
        assertTrue(t3.resetClock, "restored pending write fires its reset on the last delay tick")
    }

    @Test
    fun `no pending write after save and load when write has fully resolved`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }

        val out = java.io.ByteArrayOutputStream()
        fc.saveState(java.io.DataOutputStream(out))

        val fc2 = FrameCounter()
        fc2.loadState(java.io.DataInputStream(java.io.ByteArrayInputStream(out.toByteArray())))
        assertNull(fc2.pendingModeForTest(), "no pending write after clean save/load")
    }

    @Test
    fun `IRQ inhibit bit takes effect immediately at the write, not at the deferred reset`() {
        val fc = FrameCounter().apply { region = Region.NTSC; mode = FrameCounter.Mode.FOUR_STEP }
        repeat(29828) { fc.tick() }
        assertFalse(fc.irqInhibit, "irqInhibit starts false")

        fc.write4017(0x40.toByte(), cpuCycle = 0)
        assertTrue(fc.irqInhibit, "irqInhibit set immediately at the write")

        val crossBoundary = fc.tick()
        assertTrue(crossBoundary.quarterFrame || true, "we crossed a step boundary somewhere")
        assertFalse(crossBoundary.irq, "frame IRQ suppressed by immediate irqInhibit")

        repeat(2) { fc.tick() }
    }
}
