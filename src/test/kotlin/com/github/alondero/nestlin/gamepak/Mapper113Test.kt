package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.testGamePak
import com.github.alondero.nestlin.testutil.testRom
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class Mapper113Test {

    private fun stampPrg32kBanks(prg: ByteArray) {
        val bankCount = prg.size / 0x8000
        for (bank in 0 until bankCount) {
            java.util.Arrays.fill(
                prg, bank * 0x8000, bank * 0x8000 + 0x8000,
                (bank and 0xFF).toByte()
            )
            prg[bank * 0x8000 + 0x7FFF] = (bank xor 0xFF).toByte()
        }
    }

    private fun stampChr8kBanks(chr: ByteArray) {
        val bankCount = chr.size / 0x2000
        for (bank in 0 until bankCount) {
            java.util.Arrays.fill(
                chr, bank * 0x2000, bank * 0x2000 + 0x2000,
                (bank and 0xFF).toByte()
            )
            chr[bank * 0x2000 + 0x1FFF] = (bank xor 0xFF).toByte()
        }
    }

    private fun newMapper113(
        prgBanks32k: Int = 8,
        chrBanks8k: Int = 16,
        mirroring: Header.Mirroring = Header.Mirroring.HORIZONTAL
    ): Mapper113 {
        val pak = testGamePak {
            mapper = 113
            prgKb = prgBanks32k * 32
            chrKb = chrBanks8k * 8
            verticalMirroring = mirroring == Header.Mirroring.VERTICAL
            stampPrg32kBanks(prg)
            stampChr8kBanks(chr)
        }
        return pak.createMapper() as Mapper113
    }

    private fun reg(prg: Int = 0, chr: Int = 0, vertical: Boolean = false): Byte {
        val v = (if (vertical) 0x80 else 0x00) or
            ((prg and 0x07) shl 3) or
            ((chr and 0x08) shl 3) or
            (chr and 0x07)
        return v.toSignedByte()
    }


    @Test
    fun `mapper113 is selected for header mapper 113`() {
        assertThat(newMapper113() is Mapper113, equalTo(true))
    }


    @Test
    fun `defaults to PRG last bank across the whole 8000-FFFF window`() {
        val m = newMapper113(prgBanks32k = 8)
        val last = 7
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(last))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(last))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(last))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(last))
        assertThat(m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(last xor 0xFF))
    }

    @Test
    fun `PRG initial state reads the last bank's reset vector at FFFC-FFFD`() {
        // Mind Blower Pak's bank-3 reset vector is $B400 (the real init
        val pak = testGamePak {
            mapper = 113
            prgKb = 4 * 32
            chrKb = 8
            verticalMirroring = false
            stampPrg32kBanks(prg)
            java.util.Arrays.fill(prg, 0, 0x8000, 0xAA.toByte())
            for (bank in 1 until 4) {
                java.util.Arrays.fill(
                    prg, bank * 0x8000, bank * 0x8000 + 0x8000, 0x55.toByte()
                )
            }
        }
        val m = pak.createMapper() as Mapper113
        val lo = m.cpuRead(0xFFFC).toUnsignedInt()
        val hi = m.cpuRead(0xFFFD).toUnsignedInt()
        assertThat(lo, equalTo(0x55))
        assertThat(hi, equalTo(0x55))
    }

    @Test
    fun `4100 write sets PRG bank via bits 3-5`() {
        val m = newMapper113(prgBanks32k = 8)
        m.cpuWrite(0x4100, reg(prg = 1))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
        assertThat(m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(1 xor 0xFF))
    }

    @Test
    fun `all 8 PRG banks are reachable`() {
        val m = newMapper113(prgBanks32k = 8)
        for (bank in 0..7) {
            m.cpuWrite(0x4100, reg(prg = bank))
            assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(bank))
        }
    }

    @Test
    fun `PRG bank field is bits 3-5 only`() {
        val m = newMapper113(prgBanks32k = 8)
        m.cpuWrite(0x4100, 0xFF.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `32KB PRG bank covers the whole 8000-FFFF window (no fixed bank at C000)`() {
        val m = newMapper113(prgBanks32k = 8)
        m.cpuWrite(0x4100, reg(prg = 5))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(5))
        assertThat(m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(5 xor 0xFF))
    }

    @Test
    fun `PRG bank number larger than prgBankCount wraps modulo`() {
        val m = newMapper113(prgBanks32k = 4)
        m.cpuWrite(0x4100, reg(prg = 7))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
    }


    @Test
    fun `read below 8000 returns the data-bus value, not zero`() {
        val m = newMapper113(prgBanks32k = 8)
        m.dataBus = 0x59.toSignedByte()
        assertThat(m.cpuRead(0x59A9).toUnsignedInt(), equalTo(0x59))
    }

    @Test
    fun `read below 8000 returns whatever byte was on the data bus`() {
        val m = newMapper113(prgBanks32k = 8)
        m.dataBus = 0xC3.toSignedByte()
        assertThat(m.cpuRead(0x0001).toUnsignedInt(), equalTo(0xC3))
        assertThat(m.cpuRead(0x07FF).toUnsignedInt(), equalTo(0xC3))
        m.dataBus = 0x00.toSignedByte()
        assertThat(m.cpuRead(0x5999).toUnsignedInt(), equalTo(0x00))
        m.dataBus = 0xFF.toSignedByte()
        assertThat(m.cpuRead(0x7FFF).toUnsignedInt(), equalTo(0xFF))
    }

    @Test
    fun `read below 8000 ignores PRG bank selection`() {
        val m = newMapper113(prgBanks32k = 8)
        m.cpuWrite(0x4100, reg(prg = 5))
        m.dataBus = 0x42.toSignedByte()
        assertThat(m.cpuRead(0x0001).toUnsignedInt(), equalTo(0x42))
        assertThat(m.cpuRead(0x7FFF).toUnsignedInt(), equalTo(0x42))
    }


    @Test
    fun `defaults to CHR bank 0 across 0000-1FFF`() {
        val m = newMapper113(chrBanks8k = 16)
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1FFF).toUnsignedInt(), equalTo(0 xor 0xFF))
        assertThat(m.ppuRead(0x0800).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `4100 write sets CHR bank via bit 6 + bits 0-2`() {
        val m = newMapper113(chrBanks8k = 16)
        m.cpuWrite(0x4100, reg(chr = 5))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(5))
        assertThat(m.ppuRead(0x1FFF).toUnsignedInt(), equalTo(5 xor 0xFF))
    }

    @Test
    fun `all 16 CHR banks are reachable`() {
        val m = newMapper113(chrBanks8k = 16)
        for (bank in 0..15) {
            m.cpuWrite(0x4100, reg(chr = bank))
            assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(bank))
        }
    }

    @Test
    fun `CHR bank 15 (high bit + low 3 bits set) is reachable`() {
        val m = newMapper113(chrBanks8k = 16)
        m.cpuWrite(0x4100, reg(chr = 15))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(15))
    }

    @Test
    fun `CHR bank 8 (high bit only) is reachable`() {
        val m = newMapper113(chrBanks8k = 16)
        m.cpuWrite(0x4100, reg(chr = 8))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(8))
    }

    @Test
    fun `CHR bank number larger than chrBankCount wraps modulo`() {
        val m = newMapper113(chrBanks8k = 8)
        m.cpuWrite(0x4100, reg(chr = 15))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(7))
    }


    @Test
    fun `mirroring follows iNES header (vertical) when 4100 has not been written`() {
        val m = newMapper113(mirroring = Header.Mirroring.VERTICAL)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `mirroring follows iNES header when 4100 has not been written`() {
        val m = newMapper113(mirroring = Header.Mirroring.HORIZONTAL)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `bit 7 of 4100 write selects mirroring (1=vert, 0=horiz)`() {
        val m = newMapper113(mirroring = Header.Mirroring.HORIZONTAL)
        m.cpuWrite(0x4100, 0x80.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        m.cpuWrite(0x4100, 0x00.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `mirroring bit is independent of the PRG and CHR bits`() {
        val m = newMapper113(mirroring = Header.Mirroring.HORIZONTAL)
        m.cpuWrite(0x4100, 0xFF.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(7))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(15))
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }


    @Test
    fun `writes outside 4100-5FFF do not change state`() {
        val m = newMapper113()
        m.cpuWrite(0x4000, 0xFF.toSignedByte())
        m.cpuWrite(0x6100, 0xFF.toSignedByte())
        m.cpuWrite(0x8000, 0xFF.toSignedByte())
        m.cpuWrite(0xFFFF, 0xFF.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(7))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `writes to the 8 base pages in 4100-5FFF all decode to the same register`() {
        val m = newMapper113()
        for (page in 0x4100..0x5F00 step 0x0200) {
            m.cpuWrite(page, reg(prg = 6, chr = 5, vertical = true))
            assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(6))
            assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(5))
        }
    }

    @Test
    fun `low 8 bits of the address are aliased`() {
        val m = newMapper113()
        m.cpuWrite(0x4142, reg(prg = 6, chr = 5, vertical = true))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(6))
        m.cpuWrite(0x41FF, reg(prg = 0))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `multiple writes overwrite the register`() {
        val m = newMapper113()
        m.cpuWrite(0x4100, reg(prg = 1))
        m.cpuWrite(0x4100, reg(prg = 3))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
    }


    @Test
    fun `saveState then loadState round-trips PRG, CHR, and mirroring`() {
        val pak = testGamePak {
            mapper = 113
            prgKb = 256
            chrKb = 128
            verticalMirroring = false
            stampPrg32kBanks(prg)
            stampChr8kBanks(chr)
        }
        val original = pak.createMapper() as Mapper113
        original.cpuWrite(0x4100, reg(prg = 6, chr = 5, vertical = true))
        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { original.saveState(it) }
            baos.toByteArray()
        }
        val fresh = pak.createMapper() as Mapper113
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }
        assertThat(fresh.cpuRead(0x8000).toUnsignedInt(), equalTo(6))
        assertThat(fresh.ppuRead(0x0000).toUnsignedInt(), equalTo(5))
        assertThat(fresh.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `saveState round-trips CHR RAM when present`() {
        val pak = testGamePak {
            mapper = 113
            prgKb = 256
            chrKb = 0
            stampPrg32kBanks(prg)
        }
        val m = pak.createMapper() as Mapper113
        m.ppuWrite(0x0123, 0x77.toSignedByte())
        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = pak.createMapper() as Mapper113
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }
        assertThat(fresh.ppuRead(0x0123).toUnsignedInt(), equalTo(0x77))
    }


    @Test
    fun `snapshot reflects all current state`() {
        val m = newMapper113(prgBanks32k = 8, chrBanks8k = 16, mirroring = Header.Mirroring.HORIZONTAL)
        m.cpuWrite(0x4100, reg(prg = 6, chr = 5, vertical = true))
        val snap = m.snapshot()
        assertThat(snap.mapperId, equalTo(113))
        assertThat(snap.banks["prgBank"], equalTo(6))
        assertThat(snap.banks["chrBank"], equalTo(5))
        assertThat(snap.registers["verticalMirroring"], equalTo(1))
    }

    @Test
    fun `snapshot reports header mirroring when 4100 has not been written`() {
        val m = newMapper113(mirroring = Header.Mirroring.VERTICAL)
        val snap = m.snapshot()
        assertThat(snap.registers["verticalMirroring"], equalTo(1))
    }

    @Test
    fun `snapshot reports horizontal mirroring after a 0x00 write`() {
        val m = newMapper113(mirroring = Header.Mirroring.VERTICAL)
        m.cpuWrite(0x4100, 0x10.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.registers["verticalMirroring"], equalTo(0))
    }


    @Test
    fun `missing CHR ROM falls back to 8KB CHR RAM`() {
        val pak = testGamePak {
            mapper = 113
            prgKb = 256
            chrKb = 0
            stampPrg32kBanks(prg)
        }
        val m = pak.createMapper() as Mapper113
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        m.ppuWrite(0x0000, 0x42.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0x42))
    }
}
