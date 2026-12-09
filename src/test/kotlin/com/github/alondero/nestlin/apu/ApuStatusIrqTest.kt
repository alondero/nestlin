package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.Apu
import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toSignedByte
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*

class ApuStatusIrqTest {

    private fun newApu(): Apu = Memory.createWithApu().second

    @Test
    fun `reading $4015 does NOT clear the DMC interrupt flag`() {
        val apu = newApu()
        apu.dmc.irqEnabled = true
        apu.dmc.irqPending = true

        val status = apu.handleRegisterRead(0x15)
        assertTrue(status.isBitSet(7), "DMC IRQ must be reported in status bit 7")
        assertTrue(apu.dmc.irqPending, "reading \$4015 must NOT clear the DMC IRQ")
    }

    @Test
    fun `writing $4015 clears the DMC interrupt flag even when enabling the channel`() {
        val apu = newApu()
        apu.dmc.irqEnabled = true
        apu.dmc.irqPending = true

        apu.handleRegisterWrite(0x15, 0x10.toSignedByte())
        assertFalse(apu.dmc.irqPending, "writing \$4015 must clear the DMC IRQ")
    }

    @Test
    fun `reading $4015 still clears the frame interrupt flag`() {
        val apu = newApu()
        repeat(29829) { apu.tick() }
        assertTrue(apu.isIrqPending(), "frame IRQ should be pending at the sequence end")

        val status = apu.handleRegisterRead(0x15)
        assertTrue(status.isBitSet(6), "frame IRQ must be reported in status bit 6")
        assertFalse(apu.isIrqPending(), "reading \$4015 must clear the frame IRQ")
    }
}
