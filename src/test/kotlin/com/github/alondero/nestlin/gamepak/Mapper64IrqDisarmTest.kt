package com.github.alondero.nestlin.gamepak

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper64IrqDisarmTest {

    private fun mapper64(): Mapper64 {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = 4
        header[5] = 4
        header[6] = ((64 and 0x0F) shl 4).toByte()
        header[7] = (64 and 0xF0).toByte()
        val prg = ByteArray(8 * 0x2000) { ((it / 0x2000) and 0xFF).toByte() }
        val chr = ByteArray(32 * 0x400) { ((it / 0x400) and 0xFF).toByte() }
        return Mapper64(GamePak(header + prg + chr))
    }

    private fun armAndCountToFire(m: Mapper64, latch: Int): Int {
        m.cpuWrite(0xC000, latch.toByte())
        m.cpuWrite(0xC001, 0x00)
        m.cpuWrite(0xE001, 0x00)
        var edges = 0
        while (!m.isIrqPending() && edges < 1000) {
            m.notifyA12Edge(true)
            edges++
        }
        return edges
    }

    @Test
    fun `disarm latch 0xFE does not raise a spurious second irq`() {
        val m = mapper64()

        val edgesToFirstFire = armAndCountToFire(m, 0x3F)
        assertThat("split IRQ should fire once armed", m.isIrqPending(), equalTo(true))

        m.cpuWrite(0xE000, 0x00)
        m.acknowledgeIrq()
        m.cpuWrite(0xC001, 0x00)
        m.cpuWrite(0xC000, 0xFE.toByte())
        m.cpuWrite(0xE001, 0x00)
        assertThat("pending cleared after disable+ack", m.isIrqPending(), equalTo(false))

        for (i in 0 until 240) {
            m.notifyA12Edge(true)
            assertThat(
                "disarm latch 0xFE must not fire within 240 scanlines (edge $i)",
                m.isIrqPending(), equalTo(false)
            )
        }

        assertThat(edgesToFirstFire > 1, equalTo(true))
    }

    @Test
    fun `reload to zero never fires on its own - only decrement to zero does`() {
        val m = mapper64()
        m.cpuWrite(0xC000, 0xFE.toByte())
        m.cpuWrite(0xC001, 0x00)
        m.cpuWrite(0xE001, 0x00)
        m.notifyA12Edge(true)
        assertThat("reload-to-zero must not raise IRQ", m.isIrqPending(), equalTo(false))
    }
}
