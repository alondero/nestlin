package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class Vrc4Test {

    private fun createTestGamePak(
        mapperNumber: Int = 25,
        prg8k: Int = 8,
        chr1k: Int = 32,
        mirroring: Header.Mirroring = Header.Mirroring.VERTICAL
    ): GamePak {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = (prg8k / 2).toByte()
        header[5] = (chr1k / 8).toByte()
        val mirrorBit = if (mirroring == Header.Mirroring.VERTICAL) 0x01 else 0x00
        header[6] = (((mapperNumber and 0x0F) shl 4) or mirrorBit).toByte()
        header[7] = (mapperNumber and 0xF0).toByte()
        val prg = ByteArray(prg8k * 0x2000) { ((it / 0x2000) and 0xFF).toByte() }
        val chr = ByteArray(chr1k * 0x400) { ((it / 0x400) and 0xFF).toByte() }
        return GamePak(header + prg + chr)
    }

    private fun Mapper.vrc25write(group: Int, sub: Int, value: Int) {
        val low = (sub and 0x01) shl 1
        val high = (sub and 0x02) shr 1
        cpuWrite(group or low or high, value.toSignedByte())
    }


    @Test
    fun `mapper 21 is selected for header mapper 21`() {
        assertThat(createTestGamePak(mapperNumber = 21).createMapper() is Mapper21, equalTo(true))
    }

    @Test
    fun `mapper 23 is selected for header mapper 23`() {
        assertThat(createTestGamePak(mapperNumber = 23).createMapper() is Mapper23, equalTo(true))
    }

    @Test
    fun `mapper 25 is selected for header mapper 25`() {
        assertThat(createTestGamePak(mapperNumber = 25).createMapper() is Mapper25, equalTo(true))
    }


    @Test
    fun `E000-FFFF is fixed to the last 8KB bank`() {
        val mapper = Mapper25(createTestGamePak(prg8k = 8))
        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
        assertThat(mapper.cpuRead(0xFFFF).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `default PRG bank 0 maps bank 0 at 8000`() {
        val mapper = Mapper25(createTestGamePak(prg8k = 8))
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `8000 PRG select switches the 8KB window at 8000 in swap mode 0`() {
        val mapper = Mapper25(createTestGamePak(prg8k = 8))
        mapper.vrc25write(0x8000, 0, 3)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(mapper.cpuRead(0x9FFF).toUnsignedInt(), equalTo(3))
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
    }

    @Test
    fun `A000 PRG select switches the 8KB window at A000`() {
        val mapper = Mapper25(createTestGamePak(prg8k = 8))
        mapper.vrc25write(0xA000, 0, 5)
        assertThat(mapper.cpuRead(0xA000).toUnsignedInt(), equalTo(5))
        assertThat(mapper.cpuRead(0xBFFF).toUnsignedInt(), equalTo(5))
    }

    @Test
    fun `PRG swap mode 1 moves prg0 from 8000 to C000`() {
        val mapper = Mapper25(createTestGamePak(prg8k = 8))
        mapper.vrc25write(0x8000, 0, 3)
        mapper.vrc25write(0x9000, 2, 0x02)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(6))
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(3))
        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
    }


    @Test
    fun `WRAM at 6000 is gated by the wramEnabled bit and reads zero when disabled`() {
        val mapper = Mapper25(createTestGamePak())
        mapper.cpuWrite(0x6000, 0x42.toSignedByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `enabling WRAM via 9002 bit 0 makes 6000 a writable RAM page`() {
        val mapper = Mapper25(createTestGamePak())
        mapper.vrc25write(0x9000, 2, 0x01)
        mapper.cpuWrite(0x6000, 0x42.toSignedByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
        assertThat(mapper.batteryDirty, equalTo(true))
    }


    @Test
    fun `each CHR window selects an independent 1KB bank`() {
        val mapper = Mapper25(createTestGamePak(chr1k = 64))
        val groups = listOf(0xB000, 0xB000, 0xC000, 0xC000, 0xD000, 0xD000, 0xE000, 0xE000)
        for (window in 0..7) {
            val group = groups[window]
            val pairOffset = (window % 2) * 2
            val bankValue = window + 8
            mapper.vrc25write(group, pairOffset + 0, bankValue and 0x0F)
            mapper.vrc25write(group, pairOffset + 1, (bankValue shr 4) and 0x1F)
        }
        for (window in 0..7) {
            val addr = window * 0x400
            assertThat("window $window", mapper.ppuRead(addr).toUnsignedInt(), equalTo(window + 8))
        }
    }

    @Test
    fun `CHR high nibble adds bank bits 4-8 for 9-bit bank addresses`() {
        val mapper = Mapper25(createTestGamePak(chr1k = 32))
        mapper.vrc25write(0xB000, 0, 0x05)
        mapper.vrc25write(0xB000, 1, 0x01)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(21))
    }

    @Test
    fun `CHR RAM is writable when chrRom is empty`() {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = 0x02.toByte()
        header[5] = 0x00.toByte()
        header[6] = (((25 and 0x0F) shl 4) or 0x00).toByte()
        header[7] = (25 and 0xF0).toByte()
        val prg = ByteArray(0x8000) { ((it / 0x2000) and 0xFF).toByte() }
        val mapper = Mapper25(GamePak(header + prg))
        mapper.ppuWrite(0x0000, 0x77.toSignedByte())
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(0x77))
    }


    @Test
    fun `9000 mirroring control covers all four VRC4 modes`() {
        val mapper = Mapper25(createTestGamePak(mirroring = Header.Mirroring.HORIZONTAL))
        mapper.vrc25write(0x9000, 0, 0x00)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        mapper.vrc25write(0x9000, 0, 0x01)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
        mapper.vrc25write(0x9000, 0, 0x02)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
        mapper.vrc25write(0x9000, 0, 0x03)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }

    @Test
    fun `mirroring falls back to header when no override has been written`() {
        val v = Mapper25(createTestGamePak(mirroring = Header.Mirroring.VERTICAL))
        assertThat(v.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        val h = Mapper25(createTestGamePak(mirroring = Header.Mirroring.HORIZONTAL))
        assertThat(h.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }


    private fun Mapper.startIrq(latch: Int, cycleMode: Boolean) {
        vrc25write(0xF000, 0, latch and 0x0F)
        vrc25write(0xF000, 1, (latch shr 4) and 0x0F)
        val ctrl = 0x02 or (if (cycleMode) 0x04 else 0x00)
        vrc25write(0xF000, 2, ctrl)
    }

    @Test
    fun `cycle mode IRQ fires after 256 - latch CPU cycles`() {
        val mapper = Mapper25(createTestGamePak())
        mapper.startIrq(latch = 0xFE, cycleMode = true)
        mapper.tickCpuCycle()
        assertThat("not yet pending", mapper.isIrqPending(), equalTo(false))
        mapper.tickCpuCycle()
        assertThat("pending after wrap", mapper.isIrqPending(), equalTo(true))
    }

    @Test
    fun `cycle mode IRQ is gated by the enable bit even on wrap`() {
        val mapper = Mapper25(createTestGamePak())
        mapper.startIrq(latch = 0xFD, cycleMode = true)
        mapper.vrc25write(0xF000, 2, 0x04)
        repeat(10) { mapper.tickCpuCycle() }
        assertThat(mapper.isIrqPending(), equalTo(false))
    }

    @Test
    fun `scanline mode prescaler takes ~341 CPU cycles to clock the counter once`() {
        val mapper = Mapper25(createTestGamePak())
        mapper.startIrq(latch = 0xFF, cycleMode = false)
        repeat(113) { mapper.tickCpuCycle() }
        assertThat("not yet at scanline boundary", mapper.isIrqPending(), equalTo(false))
        mapper.tickCpuCycle()
        assertThat("pending after one scanline", mapper.isIrqPending(), equalTo(true))
    }

    @Test
    fun `writing F003 acknowledge clears pending and copies A to E`() {
        val mapper = Mapper25(createTestGamePak())
        mapper.startIrq(latch = 0xFF, cycleMode = true)
        mapper.tickCpuCycle()
        assertThat("setup: IRQ fired", mapper.isIrqPending(), equalTo(true))

        mapper.vrc25write(0xF000, 2, 0x06)
        mapper.tickCpuCycle()
        assertThat("IRQ re-fires", mapper.isIrqPending(), equalTo(true))

        mapper.vrc25write(0xF000, 3, 0)
        assertThat("pending cleared by ack", mapper.isIrqPending(), equalTo(false))
        repeat(10) { mapper.tickCpuCycle() }
        assertThat("counter halted by A=0 ack", mapper.isIrqPending(), equalTo(false))
    }

    @Test
    fun `IRQ reload uses the 8-bit latch low+high nibbles together`() {
        val mapper = Mapper25(createTestGamePak())
        mapper.vrc25write(0xF000, 0, 0x05)
        mapper.vrc25write(0xF000, 1, 0x03)
        mapper.vrc25write(0xF000, 2, 0x06)
        assertThat(mapper.snapshot().irqState!!["irqCounter"], equalTo(0x35 as Any))
    }


    @Test
    fun `save and load round-trips banking, WRAM, and IRQ state`() {
        val original = Mapper25(createTestGamePak())
        original.vrc25write(0x8000, 0, 3)
        original.vrc25write(0xA000, 0, 5)
        original.vrc25write(0x9000, 2, 0x01)
        original.cpuWrite(0x6000, 0x42.toSignedByte())
        original.vrc25write(0x9000, 0, 0x02)
        original.vrc25write(0xB000, 0, 0x07)
        original.vrc25write(0xB000, 1, 0x01)
        original.startIrq(latch = 0x80, cycleMode = true)
        original.tickCpuCycle()

        val bytes = ByteArrayOutputStream().also { original.saveState(DataOutputStream(it)) }.toByteArray()

        val restored = Mapper25(createTestGamePak())
        restored.loadState(DataInputStream(ByteArrayInputStream(bytes)))

        assertThat(restored.snapshot(), equalTo(original.snapshot()))
        assertThat(restored.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
        assertThat(restored.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(restored.cpuRead(0xA000).toUnsignedInt(), equalTo(5))
        assertThat(restored.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
        assertThat(restored.ppuRead(0x0000).toUnsignedInt(), equalTo(0x17))
    }

    @Test
    fun `loadState rejects a mismatched version byte`() {
        val mapper = Mapper25(createTestGamePak())
        val bogus = ByteArrayOutputStream().also {
            DataOutputStream(it).writeByte(0xFF)
        }.toByteArray()
        try {
            mapper.loadState(DataInputStream(ByteArrayInputStream(bogus)))
            assert(false) { "expected IncompatibleSaveStateException" }
        } catch (e: com.github.alondero.nestlin.SaveState.IncompatibleSaveStateException) {
        }
    }
}
