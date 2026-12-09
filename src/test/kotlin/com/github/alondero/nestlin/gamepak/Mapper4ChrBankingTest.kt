package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper4ChrBankingTest {

    private fun buildIne(prg: ByteArray, chr: ByteArray, mapperId: Int = 4): ByteArray {
        require(prg.size % 0x4000 == 0) { "PRG must be a multiple of 16KB" }
        require(chr.size % 0x2000 == 0) { "CHR must be a multiple of 8KB" }
        val header = ByteArray(16).apply {
            this[0] = 'N'.code.toByte(); this[1] = 'E'.code.toByte()
            this[2] = 'S'.code.toByte(); this[3] = 0x1A.toByte()
            this[4] = (prg.size / 0x4000).toByte()
            this[5] = (chr.size / 0x2000).toByte()
            this[6] = ((mapperId and 0x0F) shl 4).toByte()
            this[7] = (mapperId and 0xF0).toByte()
        }
        return header + prg + chr
    }

    private fun makeStampedChr(banks1k: Int): ByteArray {
        val chr = ByteArray(banks1k * 0x400)
        for (bank in 0 until banks1k) {
            chr[bank * 0x400] = (bank and 0xFF).toByte()
            chr[bank * 0x400 + 0x3FF] = (bank xor 0xFF).toByte()
        }
        return chr
    }

    private fun mmc3Write(mapper: Mapper4, bankSelect: Int, value: Int) {
        mapper.cpuWrite(0x8000, bankSelect.toSignedByte())
        mapper.cpuWrite(0x8001, value.toSignedByte())
    }

    @Test
    fun `R1 in inverted mode reads from (bank and 0xFE) times 0x400`() {
        val chr = makeStampedChr(banks1k = 256)
        val prg = ByteArray(0x4000 * 2)
        val gp = GamePak(buildIne(prg, chr))
        val mapper = gp.createMapper() as Mapper4

        mmc3Write(mapper, 0x80 or 1, 186)

        assertThat(mapper.ppuRead(0x1800).toUnsignedInt(), equalTo(186))
        assertThat(mapper.ppuRead(0x1800 + 0x3FF).toUnsignedInt(), equalTo(186 xor 0xFF))
        assertThat(mapper.ppuRead(0x1C00).toUnsignedInt(), equalTo(187))
    }

    @Test
    fun `R0 in inverted mode reads from (bank and 0xFE) times 0x400`() {
        val chr = makeStampedChr(banks1k = 256)
        val prg = ByteArray(0x4000 * 2)
        val gp = GamePak(buildIne(prg, chr))
        val mapper = gp.createMapper() as Mapper4

        mmc3Write(mapper, 0x80 or 0, 100)

        assertThat(mapper.ppuRead(0x1000).toUnsignedInt(), equalTo(100))
        assertThat(mapper.ppuRead(0x1400).toUnsignedInt(), equalTo(101))
    }

    @Test
    fun `R0 in normal mode reads from (bank and 0xFE) times 0x400`() {
        val chr = makeStampedChr(banks1k = 256)
        val prg = ByteArray(0x4000 * 2)
        val gp = GamePak(buildIne(prg, chr))
        val mapper = gp.createMapper() as Mapper4

        mmc3Write(mapper, 0x00 or 0, 50)

        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(50))
        assertThat(mapper.ppuRead(0x0400).toUnsignedInt(), equalTo(51))
    }

    @Test
    fun `R0_R1 bit 0 is ignored - odd bank value gives same window as even`() {
        val chr = makeStampedChr(banks1k = 256)
        val prg = ByteArray(0x4000 * 2)
        val gp = GamePak(buildIne(prg, chr))
        val mapper = gp.createMapper() as Mapper4

        mmc3Write(mapper, 0x80 or 1, 185)
        assertThat(mapper.ppuRead(0x1800).toUnsignedInt(), equalTo(184))
    }


    private fun mapper4WithOneBankPrg(): Mapper4 {
        val header = ByteArray(16).apply {
            this[0] = 'N'.code.toByte(); this[1] = 'E'.code.toByte()
            this[2] = 'S'.code.toByte(); this[3] = 0x1A.toByte()
            this[4] = 1
            this[5] = 1
            this[6] = (4 shl 4).toByte()
            this[7] = 0
        }
        val gp = GamePak(header + ByteArray(0x4000) + ByteArray(0x2000))
        val mapper = Mapper4(gp)

        val programRomField = Mapper4::class.java.getDeclaredField("programRom")
        programRomField.isAccessible = true
        programRomField.set(mapper, ByteArray(0x2000))

        val prgBankCountField = Mapper4::class.java.getDeclaredField("prgBankCount")
        prgBankCountField.isAccessible = true
        prgBankCountField.setInt(mapper, 1)

        return mapper
    }

    @Test
    fun `1-bank PRG does not throw on cpuRead of 8000 and A000 windows`() {
        val mapper = mapper4WithOneBankPrg()
        mapper.cpuRead(0x8000)
        mapper.cpuRead(0x9FFF)
        mapper.cpuRead(0xA000)
        mapper.cpuRead(0xBFFF)
    }

    @Test
    fun `1-bank PRG does not throw on cpuRead of C000 window in prgMode 0`() {
        val mapper = mapper4WithOneBankPrg()
        mapper.cpuRead(0xC000)
        mapper.cpuRead(0xDFFF)
    }

    @Test
    fun `1-bank PRG does not throw on cpuRead of 8000 window in prgMode 1`() {
        val mapper = mapper4WithOneBankPrg()
        mapper.cpuWrite(0x8000, 0x40.toSignedByte())
        mapper.cpuRead(0x8000)
        mapper.cpuRead(0x9FFF)
    }

    @Test
    fun `1-bank PRG does not throw on cpuRead of E000 window`() {
        val mapper = mapper4WithOneBankPrg()
        mapper.cpuRead(0xE000)
        mapper.cpuRead(0xFFFF)
    }
}
