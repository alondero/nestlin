package com.github.alondero.nestlin

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class ApuPeekTest {

    private fun apuWithFrameIrqPending(): Apu {
        val (_, apu) = Memory.createWithApu()
        apu.handleRegisterWrite(0x17, 0)
        var ticks = 0
        while (!apu.isIrqPending() && ticks < 50_000) {
            apu.tick()
            ticks++
        }
        return apu
    }

    @Test
    fun `peek of status does not clear pending IRQ flags`() {
        val apu = apuWithFrameIrqPending()
        assertThat("frame IRQ should be pending after running the frame counter",
            apu.isIrqPending(), equalTo(true))

        val peeked = apu.peekRegisterRead(0x15)

        assertThat(peeked.toInt() and 0x40, equalTo(0x40))
        assertThat(apu.isIrqPending(), equalTo(true))
    }

    @Test
    fun `real status read clears the IRQ that peek preserved`() {
        val apu = apuWithFrameIrqPending()
        apu.peekRegisterRead(0x15)
        assertThat(apu.isIrqPending(), equalTo(true))

        apu.handleRegisterRead(0x15)
        assertThat(apu.isIrqPending(), equalTo(false))
    }

    @Test
    fun `peek of a non-status register returns the backing byte`() {
        val (_, apu) = Memory.createWithApu()
        apu.handleRegisterWrite(0x03, 0xAB.toByte())

        assertThat(apu.peekRegisterRead(0x03), equalTo(0xAB.toByte()))
    }
}
