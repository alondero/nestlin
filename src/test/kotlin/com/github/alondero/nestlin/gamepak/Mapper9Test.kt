package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper9Test {

    private fun buildIne(prg: ByteArray, chr: ByteArray, mapperId: Int = 9): ByteArray {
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

    private fun makeStampedPrg(banks8k: Int): ByteArray {
        val prg = ByteArray(banks8k * 0x2000)
        for (bank in 0 until banks8k) {
            prg[bank * 0x2000] = (bank and 0xFF).toByte()
            prg[bank * 0x2000 + 0x1FFF] = (bank xor 0xFF).toByte()
        }
        return prg
    }

    private fun makeStampedChr(banks4k: Int): ByteArray {
        val chr = ByteArray(banks4k * 0x1000)
        for (bank in 0 until banks4k) {
            chr[bank * 0x1000] = (bank and 0xFF).toByte()
            chr[bank * 0x1000 + 0x0FFF] = (bank xor 0xFF).toByte()
        }
        return chr
    }

    private fun buildMapper(prgBanks8k: Int = 16, chrBanks4k: Int = 8): Mapper9 {
        val prg = makeStampedPrg(((prgBanks8k + 1) and 0xFE.toInt()))
        val chr = makeStampedChr(chrBanks4k)
        val gp = GamePak(buildIne(prg, chr))
        return gp.createMapper() as Mapper9
    }

    @Test
    fun `prg fixed banks at A000 C000 E000 are last three banks`() {
        val mapper = buildMapper(prgBanks8k = 16)

        assertThat(mapper.cpuRead(0xA000).toUnsignedInt(), equalTo(13))
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(14))
        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(15))
    }

    @Test
    fun `prg fixed banks unchanged by writes to A000 register`() {
        val mapper = buildMapper(prgBanks8k = 16)

        mapper.cpuWrite(0xA000, 0x05.toSignedByte())

        assertThat(mapper.cpuRead(0xA000).toUnsignedInt(), equalTo(13))
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(14))
        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(15))
    }

    @Test
    fun `prg bank select sets switchable window at 8000`() {
        val mapper = buildMapper(prgBanks8k = 16)

        mapper.cpuWrite(0xA000, 0x03.toSignedByte())
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(3))

        mapper.cpuWrite(0xA000, 0x07.toSignedByte())
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `chr latch 0 read at 0FE8 selects FE bank for subsequent reads`() {
        val mapper = buildMapper(chrBanks4k = 8)

        mapper.cpuWrite(0xB000, 0x01.toSignedByte())
        mapper.cpuWrite(0xC000, 0x04.toSignedByte())

        mapper.ppuRead(0x0FD8)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(1))

        mapper.ppuRead(0x0FE8)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(4))
    }

    @Test
    fun `chr latch trigger fires after returning data from current bank`() {
        val mapper = buildMapper(chrBanks4k = 8)

        mapper.cpuWrite(0xB000, 0x02.toSignedByte())
        mapper.cpuWrite(0xC000, 0x05.toSignedByte())

        mapper.ppuRead(0x0FE8)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(5))

        mapper.ppuRead(0x0FD8)

        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(2))
    }

    @Test
    fun `chr latch 1 is independent of latch 0`() {
        val mapper = buildMapper(chrBanks4k = 8)

        mapper.cpuWrite(0xB000, 0x01.toSignedByte())
        mapper.cpuWrite(0xC000, 0x04.toSignedByte())
        mapper.cpuWrite(0xD000, 0x02.toSignedByte())
        mapper.cpuWrite(0xE000, 0x06.toSignedByte())

        mapper.ppuRead(0x0FD8)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(1))

        mapper.ppuRead(0x1FE8)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
        assertThat(mapper.ppuRead(0x1000).toUnsignedInt(), equalTo(6))

        mapper.ppuRead(0x1FD8)
        assertThat(mapper.ppuRead(0x1000).toUnsignedInt(), equalTo(2))
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `latch transitions only fire on bytes 0xFD8 to 0xFDF and 0xFE8 to 0xFEF`() {
        val mapper = buildMapper(chrBanks4k = 8)

        mapper.cpuWrite(0xB000, 0x01.toSignedByte())
        mapper.cpuWrite(0xC000, 0x04.toSignedByte())

        mapper.ppuRead(0x0FD8)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(1))

        mapper.ppuRead(0x0FD0)
        mapper.ppuRead(0x0FD7)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(1))

        mapper.ppuRead(0x0FE0)
        mapper.ppuRead(0x0FE7)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(1))

        mapper.ppuRead(0x0FEF)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(4))
    }

    @Test
    fun `mirroring register at F000 selects vertical or horizontal`() {
        val mapper = buildMapper()

        mapper.cpuWrite(0xF000, 0x00.toSignedByte())
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))

        mapper.cpuWrite(0xF000, 0x01.toSignedByte())
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))

        mapper.cpuWrite(0xFFFF, 0x00.toSignedByte())
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }
}
