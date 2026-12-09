package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.testGamePak
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class Vrc6Test {


    @Test
    fun `mapper24 is selected for header mapper 24`() {
        val gp = testGamePak {
            mapper = 24
            prgKb = 128
            chrKb = 64
        }
        assertThat(gp.createMapper() is Mapper24, equalTo(true))
    }

    @Test
    fun `mapper26 is selected for header mapper 26`() {
        val gp = testGamePak {
            mapper = 26
            prgKb = 128
            chrKb = 64
        }
        assertThat(gp.createMapper() is Mapper26, equalTo(true))
    }


    @Test
    fun `defaults to prg bank 0 at 8000 and A000, last at E000`() {
        val m = newVrc6a(prgKb = 128)
        assertThat("8000 = 8KB bank 0", m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat("A000 = 8KB bank 1 (second half of 16K window)",
            m.cpuRead(0xA000).toUnsignedInt(), equalTo(1))
        assertThat("C000 = 8KB bank 0", m.cpuRead(0xC000).toUnsignedInt(), equalTo(0))
        assertThat("E000 = last 8KB bank (15)", m.cpuRead(0xE000).toUnsignedInt(), equalTo(15))
        assertThat("FFFF = 0 (only byte 0 of last 8KB is stamped)", m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `8000 write sets the 16K prg bank with low 4 bits`() {
        val m = newVrc6a(prgKb = 128)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        assertThat("8000 = 8KB bank 10", m.cpuRead(0x8000).toUnsignedInt(), equalTo(10))
        assertThat("A000 = 8KB bank 11", m.cpuRead(0xA000).toUnsignedInt(), equalTo(11))
        assertThat("C000 = 8KB bank 0 still", m.cpuRead(0xC000).toUnsignedInt(), equalTo(0))
        assertThat("E000 = last 8KB bank (15) still", m.cpuRead(0xE000).toUnsignedInt(), equalTo(15))
    }

    @Test
    fun `c000 write sets the 8K prg bank with low 5 bits`() {
        val m = newVrc6a(prgKb = 128)
        m.cpuWrite(0xC000, 0x07.toSignedByte())
        assertThat("C000 = 8KB bank 7", m.cpuRead(0xC000).toUnsignedInt(), equalTo(7))
        assertThat("8000 = 8KB bank 0 still", m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `prg bank numbers larger than the bank count wrap modulo`() {
        val m = newVrc6a(prgKb = 128)
        m.cpuWrite(0x8000, 0x42.toSignedByte())
        assertThat("8000 = 8KB bank 4 (low 4 bits of write = 2 → 16K bank 2 → 8KB bank 4)",
            m.cpuRead(0x8000).toUnsignedInt(), equalTo(4))
    }


    @Test
    fun `defaults to chr bank 0 in all 8 1KB windows`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        for (i in 0 until 8) {
            assertThat("CH bank $i default", m.ppuRead(i * 0x0400).toUnsignedInt(), equalTo(0))
        }
    }

    @Test
    fun `D000 write sets chr bank R0 in 0000 window`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xD000, 0x05.toSignedByte())
        assertThat("ppu $0000 = 1KB page 5", m.ppuRead(0x0000).toUnsignedInt(), equalTo(5))
        assertThat("ppu $0400 = 1KB page 0 still", m.ppuRead(0x0400).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `D001-D003 writes set chr banks R1-R3 in 0400-0FFF`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xD001, 0x01.toSignedByte())
        m.cpuWrite(0xD002, 0x02.toSignedByte())
        m.cpuWrite(0xD003, 0x03.toSignedByte())
        assertThat("0400 = R1 (page 1)", m.ppuRead(0x0400).toUnsignedInt(), equalTo(1))
        assertThat("0800 = R2 (page 2)", m.ppuRead(0x0800).toUnsignedInt(), equalTo(2))
        assertThat("0C00 = R3 (page 3)", m.ppuRead(0x0C00).toUnsignedInt(), equalTo(3))
    }

    @Test
    fun `E000-E003 writes set chr banks R4-R7 in 1000-1FFF`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xE000, 0x04.toSignedByte())
        m.cpuWrite(0xE001, 0x05.toSignedByte())
        m.cpuWrite(0xE002, 0x06.toSignedByte())
        m.cpuWrite(0xE003, 0x07.toSignedByte())
        assertThat("1000 = R4 (page 4)", m.ppuRead(0x1000).toUnsignedInt(), equalTo(4))
        assertThat("1400 = R5 (page 5)", m.ppuRead(0x1400).toUnsignedInt(), equalTo(5))
        assertThat("1800 = R6 (page 6)", m.ppuRead(0x1800).toUnsignedInt(), equalTo(6))
        assertThat("1C00 = R7 (page 7)", m.ppuRead(0x1C00).toUnsignedInt(), equalTo(7))
    }


    @Test
    fun `mirroring defaults to vertical (b003 MM=00) when B003 has not been written`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8, verticalMirroring = false)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `B003 bits 2-3 select mirroring mode`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xB003, 0x00.toSignedByte())
        assertThat("MM=00 → VERTICAL", m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        m.cpuWrite(0xB003, 0x04.toSignedByte())
        assertThat("MM=01 → HORIZONTAL", m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
        m.cpuWrite(0xB003, 0x08.toSignedByte())
        assertThat("MM=10 → ONE_SCREEN_LOWER", m.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
        m.cpuWrite(0xB003, 0x0C.toSignedByte())
        assertThat("MM=11 → ONE_SCREEN_UPPER", m.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }


    @Test
    fun `6000-7FFF is open-bus when WRAM is disabled`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.dataBus = 0xAB.toSignedByte()
        m.cpuWrite(0xB003, 0x00.toSignedByte())
        assertThat("read at $6000 with WRAM disabled", m.cpuRead(0x6000).toUnsignedInt(), equalTo(0xAB))
    }

    @Test
    fun `6000-7FFF is read-write when WRAM is enabled`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xB003, 0x80.toSignedByte())
        m.cpuWrite(0x6000, 0x42.toSignedByte())
        m.cpuWrite(0x7FFF, 0x99.toSignedByte())
        assertThat("read $6000", m.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
        assertThat("read $7FFF", m.cpuRead(0x7FFF).toUnsignedInt(), equalTo(0x99))
    }


    @Test
    fun `irq is not pending after power-on`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        assertThat(m.isIrqPending(), equalTo(false))
    }

    @Test
    fun `irq fires when counter wraps from FF to latch`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xF000, 0x00.toSignedByte())
        m.cpuWrite(0xF001, 0x07.toSignedByte())
        repeat(256) { m.tickCpuCycle() }
        assertThat("IRQ pending after 256 cycles", m.isIrqPending(), equalTo(true))
    }

    @Test
    fun `irq does not fire when disabled`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xF000, 0x00.toSignedByte())
        m.cpuWrite(0xF001, 0x00.toSignedByte())
        repeat(1_000) { m.tickCpuCycle() }
        assertThat("IRQ never fires when E=0", m.isIrqPending(), equalTo(false))
    }

    @Test
    fun `irq acknowledge at F002 clears pending and re-enables from A`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xF000, 0x00.toSignedByte())
        m.cpuWrite(0xF001, 0x07.toSignedByte())
        repeat(256) { m.tickCpuCycle() }
        assertThat("IRQ pending pre-ack", m.isIrqPending(), equalTo(true))
        m.cpuWrite(0xF002, 0x00.toSignedByte())
        assertThat("IRQ cleared after \$F002", m.isIrqPending(), equalTo(false))
    }


    @Test
    fun `snapshot reports prg and chr banks and mapper id`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        m.cpuWrite(0x8000, 0x03.toSignedByte())
        m.cpuWrite(0xC000, 0x05.toSignedByte())
        m.cpuWrite(0xD002, 0x07.toSignedByte())
        m.cpuWrite(0xE001, 0x09.toSignedByte())
        val snap = m.snapshot()
        assertThat("mapper id 24", snap.mapperId, equalTo(24))
        assertThat("prg16 reported", snap.banks["prg16"], equalTo(3))
        assertThat("prg8 reported", snap.banks["prg8"], equalTo(5))
        assertThat("chr0 = R0", snap.banks["chr0"], equalTo(0))
        assertThat("chr2 = R2", snap.banks["chr2"], equalTo(7))
        assertThat("chr5 = R5 (= 9)", snap.banks["chr5"], equalTo(9))
    }


    @Test
    fun `saveState then loadState round-trips all banks and mirroring`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8, verticalMirroring = false)
        m.cpuWrite(0x8000, 0x03.toSignedByte())
        m.cpuWrite(0xC000, 0x05.toSignedByte())
        m.cpuWrite(0xD000, 0x01.toSignedByte())
        m.cpuWrite(0xD001, 0x02.toSignedByte())
        m.cpuWrite(0xD002, 0x03.toSignedByte())
        m.cpuWrite(0xD003, 0x04.toSignedByte())
        m.cpuWrite(0xE000, 0x05.toSignedByte())
        m.cpuWrite(0xE001, 0x06.toSignedByte())
        m.cpuWrite(0xE002, 0x07.toSignedByte())
        m.cpuWrite(0xE003, 0x00.toSignedByte())
        m.cpuWrite(0xB003, 0x04.toSignedByte())

        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = newVrc6a(prgKb = 128, chrKb = 8, verticalMirroring = false)
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }

        assertThat("8000 = 8KB bank 6", fresh.cpuRead(0x8000).toUnsignedInt(), equalTo(6))
        assertThat("C000 = 8KB bank 5", fresh.cpuRead(0xC000).toUnsignedInt(), equalTo(5))
        assertThat("CHR 0000 = page 1 (R0=1)", fresh.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
        assertThat("CHR 0400 = page 2 (R1=2)", fresh.ppuRead(0x0400).toUnsignedInt(), equalTo(2))
        assertThat("CHR 1C00 = page 0 (R7=0)", fresh.ppuRead(0x1C00).toUnsignedInt(), equalTo(0))
        assertThat("mirroring round-trip", fresh.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }


    @Test
    fun `vrc6b sub-register decode swaps bits 0 and 1`() {
        val m = newVrc6b(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xD001, 0xAB.toSignedByte())
        assertThat("\$D001 → R2 on VRC6b (reads page 3 stamp at \$0800)",
            m.ppuRead(0x0800).toUnsignedInt(), equalTo(3))
        assertThat("\$D001 does NOT touch R1 on VRC6b", m.ppuRead(0x0400).toUnsignedInt(), equalTo(0))

        m.cpuWrite(0xD002, 0xCD.toSignedByte())
        assertThat("\$D002 → R1 on VRC6b (reads page 5 stamp at \$0400)",
            m.ppuRead(0x0400).toUnsignedInt(), equalTo(5))
    }


    @Test
    fun `expansion audio channels are 3 entries in pulse1-pulse2-saw order`() {
        val m = newVrc6a(prgKb = 128, chrKb = 8)
        val channels = m.expansionAudioChannels()
        assertThat("3 expansion channels", channels.size, equalTo(3))
        assertThat("first is Vrc6Pulse", channels[0] is Vrc6Pulse, equalTo(true))
        assertThat("second is Vrc6Pulse", channels[1] is Vrc6Pulse, equalTo(true))
        assertThat("third is Vrc6Saw", channels[2] is Vrc6Saw, equalTo(true))
    }


    private fun newVrc6a(
        prgKb: Int = 128,
        chrKb: Int = 8,
        verticalMirroring: Boolean = false
    ): Mapper24 {
        val gp = testGamePak {
            mapper = 24
            this.prgKb = prgKb
            this.chrKb = chrKb
            this.verticalMirroring = verticalMirroring
            stampPrgBanks(windowKb = 8)
            stampChrBanks(windowKb = 1)
        }
        return gp.createMapper() as Mapper24
    }

    private fun newVrc6b(
        prgKb: Int = 128,
        chrKb: Int = 8
    ): Mapper26 {
        val gp = testGamePak {
            mapper = 26
            this.prgKb = prgKb
            this.chrKb = chrKb
            stampPrgBanks(windowKb = 8)
            stampChrBanks(windowKb = 1)
        }
        return gp.createMapper() as Mapper26
    }
}
