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

class Mapper33Test {

    private fun buildIne(
        prg: ByteArray,
        chr: ByteArray,
        mirroring: Header.Mirroring = Header.Mirroring.HORIZONTAL
    ): ByteArray {
        require(prg.size % 0x4000 == 0) { "PRG must be a multiple of 16KB (iNES unit)" }
        require(chr.size % 0x2000 == 0) { "CHR must be a multiple of 8KB" }
        val header = ByteArray(16).apply {
            this[0] = 'N'.code.toByte(); this[1] = 'E'.code.toByte()
            this[2] = 'S'.code.toByte(); this[3] = 0x1A.toByte()
            this[4] = (prg.size / 0x4000).toByte()
            this[5] = (chr.size / 0x2000).toByte()
            this[6] = ((33 and 0x0F) shl 4 or when (mirroring) {
                Header.Mirroring.HORIZONTAL -> 0x00
                Header.Mirroring.VERTICAL -> 0x01
            }).toByte()
            this[7] = (33 and 0xF0).toByte()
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

    private fun makeStampedChr(size8k: Int): ByteArray {
        val total1k = size8k * 8
        val chr = ByteArray(size8k * 0x2000)
        for (page in 0 until total1k) {
            chr[page * 0x0400] = (page and 0xFF).toByte()
            chr[page * 0x0400 + 0x3FF] = (page xor 0xFF).toByte()
        }
        return chr
    }

    private fun newMapper33(
        prgBanks8k: Int = 8,
        chrSize8k: Int = 1,
        mirroring: Header.Mirroring = Header.Mirroring.HORIZONTAL
    ): Mapper33 {
        val prg = makeStampedPrg(prgBanks8k)
        val chr = makeStampedChr(chrSize8k)
        val gp = GamePak(buildIne(prg, chr, mirroring))
        return gp.createMapper() as Mapper33
    }


    @Test
    fun `mapper33 is selected for header mapper 33`() {
        assertThat(newMapper33() is Mapper33, equalTo(true))
    }


    @Test
    fun `defaults to PRG bank 0 at 8000 and A000, penultimate at C000, last at E000`() {
        val m = newMapper33(prgBanks8k = 8)
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat(m.cpuRead(0x9FFF).toUnsignedInt(), equalTo(0 xor 0xFF))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(0))
        assertThat(m.cpuRead(0xBFFF).toUnsignedInt(), equalTo(0 xor 0xFF))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
        assertThat(m.cpuRead(0xDFFF).toUnsignedInt(), equalTo(6 xor 0xFF))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
        assertThat(m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(7 xor 0xFF))
    }

    @Test
    fun `8000 write sets PRG bank 0 with low 6 bits`() {
        val m = newMapper33(prgBanks8k = 8)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        assertThat(m.cpuRead(0x9FFF).toUnsignedInt(), equalTo(5 xor 0xFF))
        m.cpuWrite(0x8000, 0xC2.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(2))
    }

    @Test
    fun `8001 write sets PRG bank 1 with low 6 bits`() {
        val m = newMapper33(prgBanks8k = 8)
        m.cpuWrite(0x8001, 0x03.toSignedByte())
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(3))
        assertThat(m.cpuRead(0xBFFF).toUnsignedInt(), equalTo(3 xor 0xFF))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `C000 and E000 windows stay fixed across PRG bank writes`() {
        val m = newMapper33(prgBanks8k = 8)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        m.cpuWrite(0x8001, 0x04.toSignedByte())
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
        assertThat(m.cpuRead(0xDFFF).toUnsignedInt(), equalTo(6 xor 0xFF))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
        assertThat(m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(7 xor 0xFF))
    }

    @Test
    fun `all 8KB PRG banks are reachable from the 8000 window`() {
        val m = newMapper33(prgBanks8k = 8)
        for (bank in 0..7) {
            m.cpuWrite(0x8000, bank.toSignedByte())
            assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(bank))
        }
    }

    @Test
    fun `all 8KB PRG banks are reachable from the A000 window`() {
        val m = newMapper33(prgBanks8k = 8)
        for (bank in 0..7) {
            m.cpuWrite(0x8001, bank.toSignedByte())
            assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(bank))
        }
    }

    @Test
    fun `PRG bank numbers larger than prgBankCount wrap modulo`() {
        val m = newMapper33(prgBanks8k = 8)
        m.cpuWrite(0x8000, 0x39.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `single 16KB PRG ROM mirrors across all four windows`() {
        val m = newMapper33(prgBanks8k = 2)
        m.cpuWrite(0x8000, 0x3F.toSignedByte())
        m.cpuWrite(0x8001, 0x3F.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(1))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(0))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(1))
    }


    @Test
    fun `8002 register decodes regardless of bits A2-A12`() {
        val m = newMapper33()
        m.cpuWrite(0x8042, 0x01.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(2))
        assertThat(m.ppuRead(0x0400).toUnsignedInt(), equalTo(3))

        val m2 = newMapper33()
        m2.cpuWrite(0x8FF2, 0x02.toSignedByte())
        assertThat(m2.ppuRead(0x0000).toUnsignedInt(), equalTo(4))

        val m3 = newMapper33()
        m3.cpuWrite(0x9FFA, 0x03.toSignedByte())
        assertThat(m3.ppuRead(0x0000).toUnsignedInt(), equalTo(6))
    }

    @Test
    fun `A000 register decodes regardless of bits A2-A12`() {
        val m = newMapper33()
        m.cpuWrite(0xA040, 0x05.toSignedByte())
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(5))
        assertThat(m.ppuRead(0x1400).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `BFFE decodes to A002`() {
        val m = newMapper33()
        m.cpuWrite(0xBFFE, 0x07.toSignedByte())
        assertThat(m.ppuRead(0x1800).toUnsignedInt(), equalTo(7))
    }


    @Test
    fun `default CHR banks are all 0 across the 8KB window`() {
        val m = newMapper33(chrSize8k = 1)
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x07FF).toUnsignedInt(), equalTo(0 xor 0xFF))
        assertThat(m.ppuRead(0x0800).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1FFF).toUnsignedInt(), equalTo(0 xor 0xFF))
    }

    @Test
    fun `8002 write sets 2KB CHR bank at 0000-07FF as pair v2 and v2+1`() {
        val m = newMapper33(chrSize8k = 1)
        m.cpuWrite(0x8002, 0x03.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(6))
        assertThat(m.ppuRead(0x03FF).toUnsignedInt(), equalTo(6 xor 0xFF))
        assertThat(m.ppuRead(0x0400).toUnsignedInt(), equalTo(7))
        assertThat(m.ppuRead(0x07FF).toUnsignedInt(), equalTo(7 xor 0xFF))
        assertThat(m.ppuRead(0x0800).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `8002 preserves the LSB - unlike MMC3 R0 R1`() {
        val m = newMapper33(chrSize8k = 2)
        m.cpuWrite(0x8002, 0x05.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(10))
        assertThat(m.ppuRead(0x0400).toUnsignedInt(), equalTo(11))
    }

    @Test
    fun `8003 write sets 2KB CHR bank at 0800-0FFF as pair v2 and v2+1`() {
        val m = newMapper33(chrSize8k = 1)
        m.cpuWrite(0x8003, 0x02.toSignedByte())
        assertThat(m.ppuRead(0x0800).toUnsignedInt(), equalTo(4))
        assertThat(m.ppuRead(0x0BFF).toUnsignedInt(), equalTo(4 xor 0xFF))
        assertThat(m.ppuRead(0x0C00).toUnsignedInt(), equalTo(5))
        assertThat(m.ppuRead(0x0FFF).toUnsignedInt(), equalTo(5 xor 0xFF))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `A000 through A003 set 1KB CHR banks at 1000-1FFF`() {
        val m = newMapper33(chrSize8k = 1)
        m.cpuWrite(0xA000, 0x01.toSignedByte())
        m.cpuWrite(0xA001, 0x02.toSignedByte())
        m.cpuWrite(0xA002, 0x03.toSignedByte())
        m.cpuWrite(0xA003, 0x04.toSignedByte())
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(1))
        assertThat(m.ppuRead(0x13FF).toUnsignedInt(), equalTo(1 xor 0xFF))
        assertThat(m.ppuRead(0x1400).toUnsignedInt(), equalTo(2))
        assertThat(m.ppuRead(0x1800).toUnsignedInt(), equalTo(3))
        assertThat(m.ppuRead(0x1C00).toUnsignedInt(), equalTo(4))
    }

    @Test
    fun `2KB and 1KB CHR writes are independent`() {
        val m = newMapper33(chrSize8k = 2)
        m.cpuWrite(0xA001, 0x07.toSignedByte())
        m.cpuWrite(0x8002, 0x04.toSignedByte())
        assertThat(m.ppuRead(0x1400).toUnsignedInt(), equalTo(7))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(8))
    }

    @Test
    fun `CHR bank writes only affect the target 1KB window`() {
        val m = newMapper33(chrSize8k = 1)
        m.cpuWrite(0xA000, 0x01.toSignedByte())
        m.cpuWrite(0xA001, 0x02.toSignedByte())
        m.cpuWrite(0xA002, 0x03.toSignedByte())
        m.cpuWrite(0xA003, 0x04.toSignedByte())
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(1))
        assertThat(m.ppuRead(0x1400).toUnsignedInt(), equalTo(2))
        assertThat(m.ppuRead(0x1800).toUnsignedInt(), equalTo(3))
        assertThat(m.ppuRead(0x1C00).toUnsignedInt(), equalTo(4))
    }

    @Test
    fun `missing CHR ROM falls back to 8KB CHR RAM`() {
        val prg = makeStampedPrg(2)
        val header = ByteArray(16).apply {
            this[0] = 'N'.code.toByte(); this[1] = 'E'.code.toByte()
            this[2] = 'S'.code.toByte(); this[3] = 0x1A.toByte()
            this[4] = 1.toByte()
            this[5] = 0.toByte()
            this[6] = ((33 and 0x0F) shl 4).toByte()
            this[7] = (33 and 0xF0).toByte()
        }
        val m = GamePak(header + prg).createMapper() as Mapper33
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        m.ppuWrite(0x1234, 0xAB.toSignedByte())
        assertThat(m.ppuRead(0x1234).toUnsignedInt(), equalTo(0xAB))
    }


    @Test
    fun `mirroring follows iNES header when 8000 has not been written`() {
        val m = newMapper33(mirroring = Header.Mirroring.HORIZONTAL)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `mirroring follows iNES header (vertical) when 8000 has not been written`() {
        val m = newMapper33(mirroring = Header.Mirroring.VERTICAL)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `bit 6 of 8000 write selects mirroring (0=vert, 1=horiz)`() {
        val m = newMapper33(mirroring = Header.Mirroring.HORIZONTAL)
        m.cpuWrite(0x8000, 0x00.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        m.cpuWrite(0x8000, 0x40.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `mirroring bit is independent of the PRG bank value`() {
        val m = newMapper33(mirroring = Header.Mirroring.VERTICAL)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        m.cpuWrite(0x8000, 0xC0.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `mirroring is not changed by writes to other registers`() {
        val m = newMapper33(mirroring = Header.Mirroring.VERTICAL)
        for (addr in listOf(0x8001, 0x8002, 0x8003, 0xA000, 0xA001, 0xA002, 0xA003, 0xBFFF)) {
            m.cpuWrite(addr, 0xFF.toSignedByte())
            assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        }
    }


    @Test
    fun `saveState then loadState round-trips all registers and mirroring`() {
        val m = newMapper33(prgBanks8k = 8, chrSize8k = 1, mirroring = Header.Mirroring.VERTICAL)
        m.cpuWrite(0x8000, 0x45.toSignedByte())
        m.cpuWrite(0x8001, 0x07.toSignedByte())
        m.cpuWrite(0x8002, 0x02.toSignedByte())
        m.cpuWrite(0x8003, 0x03.toSignedByte())
        m.cpuWrite(0xA000, 0x01.toSignedByte())
        m.cpuWrite(0xA001, 0x02.toSignedByte())
        m.cpuWrite(0xA002, 0x03.toSignedByte())
        m.cpuWrite(0xA003, 0x04.toSignedByte())

        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = newMapper33(prgBanks8k = 8, chrSize8k = 1, mirroring = Header.Mirroring.VERTICAL)
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }

        assertThat(fresh.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        assertThat(fresh.cpuRead(0xA000).toUnsignedInt(), equalTo(7))
        assertThat(fresh.cpuRead(0xC000).toUnsignedInt(), equalTo(6))
        assertThat(fresh.cpuRead(0xE000).toUnsignedInt(), equalTo(7))
        assertThat(fresh.ppuRead(0x0000).toUnsignedInt(), equalTo(4))
        assertThat(fresh.ppuRead(0x0400).toUnsignedInt(), equalTo(5))
        assertThat(fresh.ppuRead(0x0800).toUnsignedInt(), equalTo(6))
        assertThat(fresh.ppuRead(0x0C00).toUnsignedInt(), equalTo(7))
        assertThat(fresh.ppuRead(0x1000).toUnsignedInt(), equalTo(1))
        assertThat(fresh.ppuRead(0x1400).toUnsignedInt(), equalTo(2))
        assertThat(fresh.ppuRead(0x1800).toUnsignedInt(), equalTo(3))
        assertThat(fresh.ppuRead(0x1C00).toUnsignedInt(), equalTo(4))
        assertThat(fresh.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `saveState round-trips CHR RAM when present`() {
        val prg = makeStampedPrg(2)
        val header = ByteArray(16).apply {
            this[0] = 'N'.code.toByte(); this[1] = 'E'.code.toByte()
            this[2] = 'S'.code.toByte(); this[3] = 0x1A.toByte()
            this[4] = 1.toByte()
            this[5] = 0.toByte()
            this[6] = ((33 and 0x0F) shl 4).toByte()
            this[7] = (33 and 0xF0).toByte()
        }
        val m = GamePak(header + prg).createMapper() as Mapper33
        m.ppuWrite(0x0123, 0x77.toSignedByte())
        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = GamePak(header + prg).createMapper() as Mapper33
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }
        assertThat(fresh.ppuRead(0x0123).toUnsignedInt(), equalTo(0x77))
    }


    @Test
    fun `snapshot reflects all current state`() {
        val m = newMapper33()
        m.cpuWrite(0x8000, 0x02.toSignedByte())
        m.cpuWrite(0x8001, 0x03.toSignedByte())
        m.cpuWrite(0x8002, 0x01.toSignedByte())
        m.cpuWrite(0xA001, 0x04.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.mapperId, equalTo(33))
        assertThat(snap.banks["prgBank0"], equalTo(2))
        assertThat(snap.banks["prgBank1"], equalTo(3))
        assertThat(snap.banks["chrBank0"], equalTo(2))
        assertThat(snap.banks["chrBank1"], equalTo(3))
        assertThat(snap.banks["chrBank5"], equalTo(4))
        assertThat(snap.registers["horizontalMirroring"], equalTo(0))
    }

    @Test
    fun `snapshot reports horizontal mirroring after a 0x40 write`() {
        val m = newMapper33()
        m.cpuWrite(0x8000, 0x40.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.registers["horizontalMirroring"], equalTo(1))
    }
}
