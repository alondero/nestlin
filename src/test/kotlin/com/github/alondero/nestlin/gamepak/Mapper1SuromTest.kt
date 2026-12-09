package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.testGamePak
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper1SuromTest {

    private fun surom(): Mapper1 {
        val pak = testGamePak {
            mapper = 1
            prgKb = 512
            chrKb = 0
            stampPrgBanks(windowKb = 16)
        }
        return pak.createMapper() as Mapper1
    }

    private fun write5(m: Mapper1, addr: Int, value: Int) {
        for (i in 0 until 5) {
            repeat(2) { m.tickCpuCycle() }
            m.cpuWrite(addr, (((value shr i) and 1)).toSignedByte())
        }
    }

    private fun setControl(m: Mapper1, value: Int) = write5(m, 0x8000, value)
    private fun setChrBank0(m: Mapper1, value: Int) = write5(m, 0xA000, value)
    private fun setPrgBank(m: Mapper1, value: Int) = write5(m, 0xE000, value)

    @Test
    fun `CHR bit 4 selects the 256KB half for the switchable window`() {
        val m = surom()
        setControl(m, 0x0C)
        setPrgBank(m, 5)

        setChrBank0(m, 0x00)
        assertThat("lower half switchable", m.cpuRead(0x8000).toUnsignedInt(), equalTo(5))

        setChrBank0(m, 0x10)
        assertThat("upper half switchable", m.cpuRead(0x8000).toUnsignedInt(), equalTo(16 + 5))
    }

    @Test
    fun `fixed C000 bank is the last 16KB of the current 256KB half`() {
        val m = surom()
        setControl(m, 0x0C)
        setPrgBank(m, 0)

        setChrBank0(m, 0x00)
        assertThat("lower half fixed", m.cpuRead(0xC000).toUnsignedInt(), equalTo(15))

        setChrBank0(m, 0x10)
        assertThat("upper half fixed", m.cpuRead(0xC000).toUnsignedInt(), equalTo(31))
    }

    @Test
    fun `every 16KB bank across the full 512KB is reachable`() {
        val m = surom()
        setControl(m, 0x0C)
        for (bank in 0 until 32) {
            setChrBank0(m, (bank shr 4) shl 4)
            setPrgBank(m, bank and 0x0F)
            assertThat("bank $bank", m.cpuRead(0x8000).toUnsignedInt(), equalTo(bank))
        }
    }
}
