package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class Mapper22Test {

    private fun Mapper.vrc22write(group: Int, sub: Int, value: Int) {
        val low = (sub and 0x01) shl 1
        val high = (sub and 0x02) shr 1
        cpuWrite(group or low or high, value.toSignedByte())
    }

    private fun build(
        prgKb: Int = 64,
        chrKb: Int = 8,
        verticalMirroring: Boolean = true
    ): GamePak = testGamePak {
        mapper = 22
        this.prgKb = prgKb
        this.chrKb = chrKb
        this.verticalMirroring = verticalMirroring
        for (bank in 0 until prgKb / 8) {
            for (i in 0 until 0x2000) {
                prg[bank * 0x2000 + i] = (bank and 0xFF).toByte()
            }
        }
        if (chrKb > 0) {
            stampChrBanks(windowKb = 1)
        }
    }


    @Test
    fun `mapper 22 is selected for header mapper 22`() {
        assertThat(build().createMapper() is Mapper22, equalTo(true))
    }


    @Test
    fun `E000-FFFF is fixed to the last 8KB bank`() {
        val mapper = Mapper22(build(prgKb = 64))
        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
        assertThat(mapper.cpuRead(0xFFFF).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `C000-DFFF is fixed to the second-to-last 8KB bank`() {
        val mapper = Mapper22(build(prgKb = 64))
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
        assertThat(mapper.cpuRead(0xDFFF).toUnsignedInt(), equalTo(6))
    }

    @Test
    fun `default PRG banks at 8000 and A000 are bank 0`() {
        val mapper = Mapper22(build(prgKb = 32))
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0x9FFF).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0xA000).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0xBFFF).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `8000 PRG select switches the 8KB window at 8000`() {
        val mapper = Mapper22(build(prgKb = 64))
        mapper.vrc22write(0x8000, 0, 3)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(mapper.cpuRead(0x9FFF).toUnsignedInt(), equalTo(3))
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `A000 PRG select switches the 8KB window at A000`() {
        val mapper = Mapper22(build(prgKb = 64))
        mapper.vrc22write(0xA000, 0, 5)
        assertThat(mapper.cpuRead(0xA000).toUnsignedInt(), equalTo(5))
        assertThat(mapper.cpuRead(0xBFFF).toUnsignedInt(), equalTo(5))
    }

    @Test
    fun `8000 and A000 PRG selects are independent`() {
        val mapper = Mapper22(build(prgKb = 64))
        mapper.vrc22write(0x8000, 0, 2)
        mapper.vrc22write(0xA000, 0, 4)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(2))
        assertThat(mapper.cpuRead(0xA000).toUnsignedInt(), equalTo(4))
    }

    @Test
    fun `PRG bank register is 5 bits and masks to the low 5 bits`() {
        val mapper = Mapper22(build(prgKb = 64))
        mapper.vrc22write(0x8000, 0, 0x21)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
    }


    @Test
    fun `9002 swap-mode bit does NOT move prg0 to C000`() {
        val mapper = Mapper22(build(prgKb = 64))
        mapper.vrc22write(0x8000, 0, 3)
        mapper.vrc22write(0x9000, 2, 0x02)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `9002 WRAM-enable bit does NOT enable 6000 RAM`() {
        val mapper = Mapper22(build(prgKb = 64))
        mapper.vrc22write(0x9000, 2, 0x01)
        mapper.dataBus = 0x00.toSignedByte()
        mapper.cpuWrite(0x6000, 0x42.toSignedByte())
        assertThat("VRC2 has no WRAM at \$6000",
            mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
    }


    @Test
    fun `F000-F003 writes do not assert an IRQ even after many CPU cycles`() {
        val mapper = Mapper22(build(prgKb = 64))
        for (sub in 0..3) {
            mapper.vrc22write(0xF000, sub, 0xFF)
        }
        repeat(10_000) { mapper.tickCpuCycle() }
        assertThat("VRC2 has no IRQ counter — isIrqPending must always be false",
            mapper.isIrqPending(), equalTo(false))
    }


    @Test
    fun `6000-7FFF reads return the open-bus dataBus value, not zero`() {
        val mapper = Mapper22(build(prgKb = 64))
        mapper.dataBus = 0x48.toSignedByte()
        assertThat("VRC2 reads \$6000 as open bus",
            mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x48))
        assertThat("VRC2 reads \$7FFF as open bus",
            mapper.cpuRead(0x7FFF).toUnsignedInt(), equalTo(0x48))
    }

    @Test
    fun `6000-7FFF writes are silently dropped and batteryBackedRam is null`() {
        val mapper = Mapper22(build(prgKb = 64))
        mapper.dataBus = 0x00.toSignedByte()
        mapper.cpuWrite(0x6000, 0xAA.toSignedByte())
        mapper.cpuWrite(0x7FFF, 0xBB.toSignedByte())
        assertThat("VRC2 has no battery-backed RAM chip",
            mapper.batteryBackedRam(), equalTo(null))
        assertThat(mapper.batteryDirty, equalTo(false))
    }


    @Test
    fun `9000 bit 0 selects Vertical or Horizontal mirroring`() {
        val mapper = Mapper22(build(prgKb = 32, verticalMirroring = false))
        mapper.vrc22write(0x9000, 0, 0x00)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        mapper.vrc22write(0x9000, 0, 0x01)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `9000 bit 1 is ignored - 1-screen-mode writes collapse to V or H`() {
        val mapper = Mapper22(build(prgKb = 32, verticalMirroring = false))
        mapper.vrc22write(0x9000, 0, 0x02)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        mapper.vrc22write(0x9000, 0, 0x03)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `mirroring falls back to header when no 9000 write has happened`() {
        val v = Mapper22(build(prgKb = 32, verticalMirroring = true))
        assertThat(v.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        val h = Mapper22(build(prgKb = 32, verticalMirroring = false))
        assertThat(h.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }


    @Test
    fun `each of the 8 CHR windows selects an independent 1KB bank`() {
        val mapper = Mapper22(build(prgKb = 32, chrKb = 64))
        val groups = listOf(0xB000, 0xB000, 0xC000, 0xC000, 0xD000, 0xD000, 0xE000, 0xE000)
        for (window in 0..7) {
            val group = groups[window]
            val pairOffset = (window % 2) * 2
            val bankValue = window + 8
            mapper.vrc22write(group, pairOffset + 0, bankValue and 0x0F)
            mapper.vrc22write(group, pairOffset + 1, (bankValue shr 4) and 0x1F)
        }
        for (window in 0..7) {
            val addr = window * 0x400
            val expected = ((window + 8) shr 1) and 0xFF
            assertThat("window $window", mapper.ppuRead(addr).toUnsignedInt(), equalTo(expected))
        }
    }

    @Test
    fun `CHR high nibble adds bank bits 4-8 before the VRC2a right-shift`() {
        val mapper = Mapper22(build(prgKb = 32, chrKb = 32))
        mapper.vrc22write(0xB000, 0, 0x05)
        mapper.vrc22write(0xB000, 1, 0x01)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(0x0A))
    }

    @Test
    fun `CHR RAM is writable when chrRom is empty`() {
        val mapper = Mapper22(build(prgKb = 32, chrKb = 0))
        mapper.ppuWrite(0x0000, 0x77.toSignedByte())
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(0x77))
    }


    @Test
    fun `save and load round-trips banking, mirroring, and CHR state`() {
        val original = Mapper22(build(prgKb = 64, chrKb = 16, verticalMirroring = false))
        original.vrc22write(0x8000, 0, 3)
        original.vrc22write(0xA000, 0, 5)
        original.vrc22write(0x9000, 0, 0x00)
        original.vrc22write(0xB000, 0, 0x07)
        original.vrc22write(0xB000, 1, 0x01)

        val bytes = ByteArrayOutputStream().also {
            original.saveState(DataOutputStream(it))
        }.toByteArray()

        val restored = Mapper22(build(prgKb = 64, chrKb = 16, verticalMirroring = false))
        restored.loadState(DataInputStream(ByteArrayInputStream(bytes)))

        assertThat(restored.snapshot(), equalTo(original.snapshot()))
        assertThat(restored.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(restored.cpuRead(0xA000).toUnsignedInt(), equalTo(5))
        assertThat(restored.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        assertThat(restored.ppuRead(0x0000).toUnsignedInt(), equalTo(0x0B))
    }

    @Test
    fun `loadState rejects a mismatched version byte`() {
        val mapper = Mapper22(build(prgKb = 32))
        val bogus = ByteArrayOutputStream().also {
            DataOutputStream(it).writeByte(0xFF)
        }.toByteArray()
        try {
            mapper.loadState(DataInputStream(ByteArrayInputStream(bogus)))
            assert(false) { "expected IncompatibleSaveStateException" }
        } catch (e: com.github.alondero.nestlin.SaveState.IncompatibleSaveStateException) {
        }
    }


    @Test
    fun `address-pin decode uses the VRC4b swap (CPU A1→bit0, CPU A0→bit1)`() {
        val mapper = Mapper22(build(prgKb = 32, chrKb = 32))
        mapper.cpuWrite(0xB000, 0x07.toSignedByte())
        mapper.cpuWrite(0xB002, 0x01.toSignedByte())
        assertThat("sub 0 must target chr0 low nibble",
            mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(0x0B))

        mapper.cpuWrite(0xB001, 0x05.toSignedByte())
        assertThat("\$B001 must NOT clobber chr0 (proves the swap)",
            mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(0x0B))
        assertThat("\$B001 must set chr1 low nibble",
            mapper.ppuRead(0x0400).toUnsignedInt(), equalTo(0x02))
    }
}