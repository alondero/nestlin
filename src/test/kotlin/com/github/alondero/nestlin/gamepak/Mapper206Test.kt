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

class Mapper206Test {

    private fun createTestGamePak(
        prg8k: Int = 8,
        chr1k: Int = 32,
        mirroring: Header.Mirroring = Header.Mirroring.VERTICAL,
        fourScreen: Boolean = false
    ): GamePak {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = (prg8k / 2).toByte()
        header[5] = (chr1k / 8).toByte()
        val mirrorBit = if (mirroring == Header.Mirroring.VERTICAL) 0x01 else 0x00
        val fourScreenBit = if (fourScreen) 0x08 else 0x00
        header[6] = (((206 and 0x0F) shl 4) or fourScreenBit or mirrorBit).toByte()
        header[7] = (206 and 0xF0).toByte()
        val prg = ByteArray(prg8k * 0x2000) { ((it / 0x2000) and 0xFF).toByte() }
        val chr = ByteArray(chr1k * 0x400) { ((it / 0x400) and 0xFF).toByte() }
        return GamePak(header + prg + chr)
    }

    private fun makeStampedChr(banks1k: Int): ByteArray {
        val chr = ByteArray(banks1k * 0x400)
        for (bank in 0 until banks1k) {
            chr[bank * 0x400] = (bank and 0xFF).toByte()
            chr[bank * 0x400 + 0x3FF] = (bank xor 0xFF).toByte()
        }
        return chr
    }

    private fun createStampedGamePak(chr1kBanks: Int, prg8kBanks: Int = 4): GamePak {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = (prg8kBanks / 2).toByte()
        header[5] = (chr1kBanks / 8).toByte()
        header[6] = (((206 and 0x0F) shl 4) or 0x00).toByte()
        header[7] = (206 and 0xF0).toByte()
        val prg = ByteArray(prg8kBanks * 0x2000) { ((it / 0x2000) and 0xFF).toByte() }
        val chr = makeStampedChr(chr1kBanks)
        return GamePak(header + prg + chr)
    }

    private fun Mapper206.bankWrite(bankSelect: Int, value: Int) {
        cpuWrite(0x8000, bankSelect.toSignedByte())
        cpuWrite(0x8001, value.toSignedByte())
    }


    @Test
    fun `mapper 206 is selected for header mapper 206`() {
        assertThat(createTestGamePak().createMapper() is Mapper206, equalTo(true))
    }


    @Test
    fun `default banks are R6=0 at 8000 and R7=1 at A000`() {
        val m = Mapper206(createTestGamePak())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `C000 is fixed to the second-to-last PRG bank`() {
        val m = Mapper206(createTestGamePak(prg8k = 8))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
    }

    @Test
    fun `E000 is fixed to the last PRG bank`() {
        val m = Mapper206(createTestGamePak(prg8k = 8))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `R6 at 8000 and R7 at A000 switch 8KB PRG banks via 8000-8001 writes`() {
        val m = Mapper206(createTestGamePak(prg8k = 8))
        m.bankWrite(6, 3)
        m.bankWrite(7, 5)
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(m.cpuRead(0x9FFF).toUnsignedInt(), equalTo(3))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(5))
        assertThat(m.cpuRead(0xBFFF).toUnsignedInt(), equalTo(5))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `bank data low 6 bits select PRG bank - bits 6 and 7 are ignored for PRG`() {
        val m = Mapper206(createTestGamePak(prg8k = 8))
        m.bankWrite(6, 0xFF)
        assertThat(m.snapshot().banks["prgBank6"], equalTo(0x3F))
    }


    @Test
    fun `6000-7FFF reads and writes PRG-RAM`() {
        val m = Mapper206(createTestGamePak())
        m.cpuWrite(0x6000, 0x42.toSignedByte())
        m.cpuWrite(0x67FF, 0x99.toSignedByte())
        assertThat(m.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
        assertThat(m.cpuRead(0x67FF).toUnsignedInt(), equalTo(0x99))
    }

    @Test
    fun `writes to PRG-RAM set batteryDirty`() {
        val m = Mapper206(createTestGamePak())
        m.cpuWrite(0x6000, 0x42.toSignedByte())
        assertThat(m.batteryDirty, equalTo(true))
        assertThat(m.batteryBackedRam()!![0].toUnsignedInt(), equalTo(0x42))
    }


    @Test
    fun `CHR reads from bank 0 by default`() {
        val m = Mapper206(createStampedGamePak(chr1kBanks = 16))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x17FF).toUnsignedInt(), equalTo(0 xor 0xFF))
    }

    @Test
    fun `R0 selects a 2KB CHR bank at 0000-07FF - low bit ignored`() {
        val m = Mapper206(createStampedGamePak(chr1kBanks = 16))
        m.bankWrite(0, 3)
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(2))
        assertThat(m.ppuRead(0x03FF).toUnsignedInt(), equalTo(2 xor 0xFF))
        assertThat(m.ppuRead(0x0400).toUnsignedInt(), equalTo(3))
        assertThat(m.ppuRead(0x07FF).toUnsignedInt(), equalTo(3 xor 0xFF))
    }

    @Test
    fun `R1 selects a 2KB CHR bank at 0800-0FFF - low bit ignored`() {
        val m = Mapper206(createStampedGamePak(chr1kBanks = 16))
        m.bankWrite(1, 4)
        assertThat(m.ppuRead(0x0800).toUnsignedInt(), equalTo(4))
        assertThat(m.ppuRead(0x0BFF).toUnsignedInt(), equalTo(4 xor 0xFF))
        assertThat(m.ppuRead(0x0C00).toUnsignedInt(), equalTo(5))
        assertThat(m.ppuRead(0x0FFF).toUnsignedInt(), equalTo(5 xor 0xFF))
    }

    @Test
    fun `R2-R5 each select a 1KB CHR bank at 1000-1FFF`() {
        val m = Mapper206(createStampedGamePak(chr1kBanks = 16))
        m.bankWrite(2, 10)
        m.bankWrite(3, 11)
        m.bankWrite(4, 12)
        m.bankWrite(5, 13)
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(10))
        assertThat(m.ppuRead(0x13FF).toUnsignedInt(), equalTo(10 xor 0xFF))
        assertThat(m.ppuRead(0x1400).toUnsignedInt(), equalTo(11))
        assertThat(m.ppuRead(0x17FF).toUnsignedInt(), equalTo(11 xor 0xFF))
        assertThat(m.ppuRead(0x1800).toUnsignedInt(), equalTo(12))
        assertThat(m.ppuRead(0x1BFF).toUnsignedInt(), equalTo(12 xor 0xFF))
        assertThat(m.ppuRead(0x1C00).toUnsignedInt(), equalTo(13))
        assertThat(m.ppuRead(0x1FFF).toUnsignedInt(), equalTo(13 xor 0xFF))
    }

    @Test
    fun `R6-R7 do not affect CHR reads (they are PRG banks)`() {
        val m = Mapper206(createStampedGamePak(chr1kBanks = 16))
        m.bankWrite(6, 7)
        m.bankWrite(7, 7)
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(0))
    }


    @Test
    fun `bank-select latches the next data write`() {
        val m = Mapper206(createStampedGamePak(chr1kBanks = 16))
        m.cpuWrite(0x8000, 2.toSignedByte())
        m.cpuWrite(0x9FFF, 11.toSignedByte())
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(11))
    }

    @Test
    fun `bank-select register is cleared to 0 on power-on`() {
        val m = Mapper206(createTestGamePak())
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(0))
    }


    @Test
    fun `bit 6 of 8000 (PRG mode) is ignored - bank order stays 6 at 8000`() {
        val m = Mapper206(createTestGamePak(prg8k = 8))
        m.cpuWrite(0x8000, 0x47.toSignedByte())
        m.cpuWrite(0x8001, 0x05.toSignedByte())
        m.cpuWrite(0x8000, 0x46.toSignedByte())
        m.cpuWrite(0x8001, 0x03.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(5))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
    }

    @Test
    fun `bit 7 of 8000 (CHR invert) is ignored - R2-R5 stay at 1000-1FFF`() {
        val m = Mapper206(createStampedGamePak(chr1kBanks = 16))
        m.cpuWrite(0x8000, 0x82.toSignedByte())
        m.cpuWrite(0x8001, 0x09.toSignedByte())
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(9))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
    }


    @Test
    fun `currentMirroring returns header mirroring and is not affected by 8001 writes`() {
        val v = Mapper206(createTestGamePak(mirroring = Header.Mirroring.VERTICAL))
        assertThat(v.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        v.cpuWrite(0xA000, 0x01.toSignedByte())
        v.cpuWrite(0xA001, 0x80.toSignedByte())
        assertThat(v.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))

        val h = Mapper206(createTestGamePak(mirroring = Header.Mirroring.HORIZONTAL))
        assertThat(h.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `currentMirroring returns FOUR_SCREEN when header 4-screen bit is set`() {
        val m = Mapper206(createTestGamePak(fourScreen = true))
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.FOUR_SCREEN))
    }

    @Test
    fun `4-screen bit wins over the H-V bit`() {
        val m = Mapper206(createTestGamePak(mirroring = Header.Mirroring.VERTICAL, fourScreen = true))
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.FOUR_SCREEN))
    }


    @Test
    fun `no scanline IRQ is ever pending`() {
        val m = Mapper206(createTestGamePak())
        m.cpuWrite(0xC000, 0x05.toSignedByte())
        m.cpuWrite(0xC001, 0x00.toSignedByte())
        m.cpuWrite(0xE001, 0x00.toSignedByte())
        assertThat(m.isIrqPending(), equalTo(false))
        m.acknowledgeIrq()
        assertThat(m.isIrqPending(), equalTo(false))
    }


    @Test
    fun `CHR RAM is writable when chrRom is empty`() {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = 0x01.toByte()
        header[5] = 0x00.toByte()
        header[6] = (((206 and 0x0F) shl 4) or 0x00).toByte()
        header[7] = (206 and 0xF0).toByte()
        val prg = ByteArray(0x4000) { ((it / 0x2000) and 0xFF).toByte() }
        val m = Mapper206(GamePak(header + prg))
        m.ppuWrite(0x0000, 0x42.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0x42))
    }


    @Test
    fun `save and load round-trips banking and PRG-RAM`() {
        val original = Mapper206(createTestGamePak())
        original.bankWrite(0, 5)
        original.bankWrite(2, 11)
        original.bankWrite(6, 2)
        original.bankWrite(7, 4)
        original.cpuWrite(0x6000, 0x42.toSignedByte())

        val bytes = ByteArrayOutputStream().also { original.saveState(DataOutputStream(it)) }.toByteArray()

        val restored = Mapper206(createTestGamePak())
        restored.loadState(DataInputStream(ByteArrayInputStream(bytes)))

        assertThat(restored.cpuRead(0x8000).toUnsignedInt(), equalTo(2))
        assertThat(restored.cpuRead(0xA000).toUnsignedInt(), equalTo(4))
        assertThat(restored.ppuRead(0x0000).toUnsignedInt(), equalTo(4))
        assertThat(restored.ppuRead(0x1000).toUnsignedInt(), equalTo(11))
        assertThat(restored.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
    }
}
