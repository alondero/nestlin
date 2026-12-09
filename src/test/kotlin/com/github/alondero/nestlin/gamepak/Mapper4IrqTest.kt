package com.github.alondero.nestlin.gamepak

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper4IrqTest {

    private fun createTestGamePak(prgSize: Int = 2, chrSize: Int = 1): GamePak {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = prgSize.toByte()
        header[5] = chrSize.toByte()
        header[6] = 0x04.toByte()
        header[7] = 0x40.toByte()

        val prgRom = ByteArray(prgSize * 16384) { (it and 0xFF).toByte() }
        val chrRom = if (chrSize > 0) ByteArray(chrSize * 8192) { (it and 0xFF).toByte() } else ByteArray(0)

        return GamePak(header + prgRom + chrRom)
    }

    @Test
    fun `a12RisingEdgesDecrementCounter - latch=5 reload enable fire 6 edges IRQ pending`() {
        val gamePak = createTestGamePak()
        val mapper = Mapper4(gamePak)

        mapper.cpuWrite(0xC000, 5.toByte())
        mapper.cpuWrite(0xC001, 0x00)
        mapper.cpuWrite(0xE001, 0x00)

        for (i in 1..6) {
            mapper.notifyA12Edge(true)
        }

        assertThat(mapper.isIrqPending(), equalTo(true))
    }

    @Test
    fun `counterReloadsOnZero - after first IRQ fire latch+1 more edges IRQ pending again`() {
        val gamePak = createTestGamePak()
        val mapper = Mapper4(gamePak)

        mapper.cpuWrite(0xC000, 5.toByte())
        mapper.cpuWrite(0xC001, 0x00)
        mapper.cpuWrite(0xE001, 0x00)

        for (i in 1..6) {
            mapper.notifyA12Edge(true)
        }

        mapper.acknowledgeIrq()
        assertThat(mapper.isIrqPending(), equalTo(false))

        for (i in 1..6) {
            mapper.notifyA12Edge(true)
        }

        assertThat(mapper.isIrqPending(), equalTo(true))
    }

    @Test
    fun `fallingEdgesDoNotCount - interleave falling with rising only rising decrement`() {
        val gamePak = createTestGamePak()
        val mapper = Mapper4(gamePak)

        mapper.cpuWrite(0xC000, 2.toByte())
        mapper.cpuWrite(0xC001, 0x00)
        mapper.cpuWrite(0xE001, 0x00)

        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(false)
        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(true)

        assertThat(mapper.isIrqPending(), equalTo(true))
    }

    @Test
    fun `disableClearsPending - write to E000 clears isIrqPending`() {
        val gamePak = createTestGamePak()
        val mapper = Mapper4(gamePak)

        mapper.cpuWrite(0xC000, 1.toByte())
        mapper.cpuWrite(0xC001, 0x00)
        mapper.cpuWrite(0xE001, 0x00)

        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(true)

        assertThat(mapper.isIrqPending(), equalTo(true))

        mapper.cpuWrite(0xE000, 0x00)

        assertThat(mapper.isIrqPending(), equalTo(false))
    }

    @Test
    fun `reloadFlagTriggersReload - set reload flag then fire edge counter gets latch value`() {
        val gamePak = createTestGamePak()
        val mapper = Mapper4(gamePak)

        mapper.cpuWrite(0xC000, 3.toByte())
        mapper.cpuWrite(0xC001, 0x00)
        mapper.cpuWrite(0xE001, 0x00)

        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(true)

        assertThat(mapper.isIrqPending(), equalTo(true))
    }

    @Test
    fun `counterAtZeroWithoutReloadFlag also triggers reload per NESdev spec`() {
        val gamePak = createTestGamePak()
        val mapper = Mapper4(gamePak)

        mapper.cpuWrite(0xC000, 0x00)
        mapper.cpuWrite(0xC001, 0x00)

        mapper.notifyA12Edge(true)

        mapper.notifyA12Edge(true)

        assertThat(mapper.isIrqPending(), equalTo(false))
    }
}
