package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper18Test {

    private fun build(prg16k: Int = 4, chr8k: Int = 2): GamePak =
        testGamePak {
            mapper = 18
            prgKb = prg16k * 16
            chrKb = chr8k * 8
            stampPrgBanks(windowKb = 8)
            stampChrBanks(windowKb = 1)
        }


    @Test
    fun `mapper 18 dispatches to Mapper18`() {
        val mapper = build().createMapper()
        assertThat(mapper is Mapper18, equalTo(true))
    }


    @Test
    fun `E000-FFFF is fixed to the last 8KB bank`() {
        val mapper = Mapper18(build(prg16k = 4))
        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `register 8000 low-nibble selects PRG bank 0`() {
        val mapper = Mapper18(build(prg16k = 4))
        mapper.cpuWrite(0x8000, 0x03.toSignedByte())
        assertThat("prgBank0 register value", mapper.snapshot()?.banks?.get("prgBank0"), equalTo(3))
        assertThat("first byte of $8000 maps to bank 3's first byte", mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
    }

    @Test
    fun `register 8001 high-nibble composes PRG bank 0`() {
        val mapper = Mapper18(build(prg16k = 8))
        mapper.cpuWrite(0x8000, 0x02.toSignedByte())
        mapper.cpuWrite(0x8001, 0x01.toSignedByte())
        assertThat("prgBank0 = 0x12 after low=2 + high=1", mapper.snapshot()?.banks?.get("prgBank0"), equalTo(0x12))
    }

    @Test
    fun `register 8002 selects PRG bank 1 at A000-BFFF`() {
        val mapper = Mapper18(build(prg16k = 4))
        mapper.cpuWrite(0x8002, 0x01.toSignedByte())
        assertThat("prgBank1 register value", mapper.snapshot()?.banks?.get("prgBank1"), equalTo(1))
        assertThat("first byte of 0xA000 maps to bank 1's first byte", mapper.cpuRead(0xA000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `register 9000 selects PRG bank 2 at C000-DFFF`() {
        val mapper = Mapper18(build(prg16k = 4))
        mapper.cpuWrite(0x9000, 0x02.toSignedByte())
        assertThat("prgBank2 register value", mapper.snapshot()?.banks?.get("prgBank2"), equalTo(2))
        assertThat("first byte of 0xC000 maps to bank 2's first byte", mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(2))
    }


    @Test
    fun `8 CHR register pairs each select a 1KB bank`() {
        val mapper = Mapper18(build(chr8k = 2))
        val chrBaseAddrs = intArrayOf(
            0xA000, 0xA002,
            0xB000, 0xB002,
            0xC000, 0xC002,
            0xD000, 0xD002
        )
        for (window in 0..7) {
            val baseAddr = chrBaseAddrs[window]
            val target = (window + 4) and 0xFF
            mapper.cpuWrite(baseAddr,     (target and 0x0F).toSignedByte())
            mapper.cpuWrite(baseAddr + 1, ((target ushr 4) and 0x0F).toSignedByte())
        }
        for (window in 0..7) {
            val addr = window * 0x400
            assertThat(
                "CHR window $window (0x${"%04X".format(addr)})",
                mapper.ppuRead(addr).toUnsignedInt(),
                equalTo(window + 4)
            )
        }
    }


    @Test
    fun `F002 mirroring register cycles HORIZONTAL, VERTICAL, ONE_SCREEN_LOWER, ONE_SCREEN_UPPER`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xF002, 0x00.toSignedByte())
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
        mapper.cpuWrite(0xF002, 0x01.toSignedByte())
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        mapper.cpuWrite(0xF002, 0x02.toSignedByte())
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
        mapper.cpuWrite(0xF002, 0x03.toSignedByte())
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }


    @Test
    fun `F001 bit 0 enables the IRQ`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xF001, 0x00.toSignedByte())
        assertThat("disabled by default", mapper.snapshot().irqState!!["irqEnabled"], equalTo(0 as Any))
        mapper.cpuWrite(0xF001, 0x01.toSignedByte())
        assertThat("enabled after F001=0x01", mapper.snapshot().irqState!!["irqEnabled"], equalTo(1 as Any))
    }

    @Test
    fun `F001 bits 1-3 select counter width (4, 8, 12, 16-bit)`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xF001, 0x08.toSignedByte())
        assertThat(mapper.snapshot().irqState!!["irqCounterSize"], equalTo(3 as Any))
        mapper.cpuWrite(0xF001, 0x04.toSignedByte())
        assertThat(mapper.snapshot().irqState!!["irqCounterSize"], equalTo(2 as Any))
        mapper.cpuWrite(0xF001, 0x02.toSignedByte())
        assertThat(mapper.snapshot().irqState!!["irqCounterSize"], equalTo(1 as Any))
        mapper.cpuWrite(0xF001, 0x01.toSignedByte())
        assertThat(mapper.snapshot().irqState!!["irqCounterSize"], equalTo(0 as Any))
    }

    @Test
    fun `F000 reload reloads the counter from the E000-E003 nibble latch`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xE000, 0x0A.toSignedByte())
        mapper.cpuWrite(0xE001, 0x0B.toSignedByte())
        mapper.cpuWrite(0xE002, 0x0C.toSignedByte())
        mapper.cpuWrite(0xE003, 0x0D.toSignedByte())
        mapper.cpuWrite(0xF000, 0x00.toSignedByte())
        assertThat(mapper.snapshot().irqState!!["irqCounter"], equalTo(0xDCBA as Any))
    }

    @Test
    fun `counter decrements per CPU cycle when enabled`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xE000, 0x05.toSignedByte())
        mapper.cpuWrite(0xF000, 0x00.toSignedByte())
        mapper.cpuWrite(0xF001, 0x01.toSignedByte())
        mapper.tickCpuCycle()
        assertThat(mapper.snapshot().irqState!!["irqCounter"], equalTo(4 as Any))
        mapper.tickCpuCycle()
        assertThat(mapper.snapshot().irqState!!["irqCounter"], equalTo(3 as Any))
    }

    @Test
    fun `counter reaching 0 fires the IRQ (and is held at 0, not underflowed)`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xE000, 0x02.toSignedByte())
        mapper.cpuWrite(0xF000, 0x00.toSignedByte())
        mapper.cpuWrite(0xF001, 0x01.toSignedByte())
        mapper.tickCpuCycle()
        assertThat(mapper.isIrqPending(), equalTo(false))
        mapper.tickCpuCycle()
        assertThat(mapper.isIrqPending(), equalTo(true))
        assertThat(mapper.snapshot().irqState!!["irqCounter"], equalTo(0 as Any))
    }

    @Test
    fun `F000 write acknowledges a pending IRQ`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xE000, 0x01.toSignedByte())
        mapper.cpuWrite(0xF000, 0x00.toSignedByte())
        mapper.cpuWrite(0xF001, 0x01.toSignedByte())
        mapper.tickCpuCycle()
        mapper.tickCpuCycle()
        assertThat("pending after fire", mapper.isIrqPending(), equalTo(true))
        mapper.cpuWrite(0xF000, 0x00.toSignedByte())
        assertThat("cleared after F000", mapper.isIrqPending(), equalTo(false))
    }

    @Test
    fun `counter does not decrement when enable bit is clear`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xE000, 0x07.toSignedByte())
        mapper.cpuWrite(0xF000, 0x00.toSignedByte())
        mapper.cpuWrite(0xF001, 0x00.toSignedByte())
        repeat(20) { mapper.tickCpuCycle() }
        assertThat(mapper.snapshot().irqState!!["irqCounter"], equalTo(7 as Any))
        assertThat(mapper.isIrqPending(), equalTo(false))
    }

    @Test
    fun `4-bit counter wraps the masked bits only`() {
        val mapper = Mapper18(build())
        mapper.cpuWrite(0xE000, 0x0F.toSignedByte())
        mapper.cpuWrite(0xF000, 0x00.toSignedByte())
        mapper.cpuWrite(0xF001, 0x09.toSignedByte())
        repeat(15) { mapper.tickCpuCycle() }
        assertThat(mapper.isIrqPending(), equalTo(true))
    }


    @Test
    fun `save and load round-trips banking and IRQ state`() {
        val original = Mapper18(build(prg16k = 4, chr8k = 2))
        original.cpuWrite(0x8000, 0x03.toSignedByte())
        original.cpuWrite(0x8001, 0x01.toSignedByte())
        original.cpuWrite(0x8002, 0x07.toSignedByte())
        original.cpuWrite(0x9000, 0x0E.toSignedByte())
        original.cpuWrite(0xA000, 0x09.toSignedByte())
        original.cpuWrite(0xD003, 0x0F.toSignedByte())
        original.cpuWrite(0xE000, 0x0A.toSignedByte())
        original.cpuWrite(0xE001, 0x0B.toSignedByte())
        original.cpuWrite(0xE002, 0x0C.toSignedByte())
        original.cpuWrite(0xE003, 0x0D.toSignedByte())
        original.cpuWrite(0xF000, 0x00.toSignedByte())
        original.cpuWrite(0xF001, 0x01.toSignedByte())
        original.cpuWrite(0xF002, 0x02.toSignedByte())

        val bytes = java.io.ByteArrayOutputStream().also { original.saveState(java.io.DataOutputStream(it)) }.toByteArray()

        val restored = Mapper18(build(prg16k = 4, chr8k = 2))
        restored.loadState(java.io.DataInputStream(java.io.ByteArrayInputStream(bytes)))

        assertThat(restored.snapshot(), equalTo(original.snapshot()))
        assertThat("prgBank0 modulo = 3 (0x13 % 8)", restored.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(restored.ppuRead(0x0000).toUnsignedInt(), equalTo(9))
        assertThat(restored.snapshot().irqState!!["irqCounter"], equalTo(0xDCBA as Any))
        assertThat(restored.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
    }
}
