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

class Mapper65Test {

    private fun stampPrg8kBanks(prg: ByteArray) {
        val bankCount = prg.size / 0x2000
        for (bank in 0 until bankCount) {
            java.util.Arrays.fill(
                prg, bank * 0x2000, bank * 0x2000 + 0x2000,
                (bank and 0xFF).toByte()
            )
            prg[bank * 0x2000 + 0x1FFF] = (bank xor 0xFF).toByte()
        }
    }

    private fun stampChr1kBanks(chr: ByteArray) {
        val bankCount = chr.size / 0x0400
        for (bank in 0 until bankCount) {
            java.util.Arrays.fill(
                chr, bank * 0x0400, bank * 0x0400 + 0x0400,
                (bank and 0xFF).toByte()
            )
            chr[bank * 0x0400 + 0x03FF] = (bank xor 0xFF).toByte()
        }
    }

    private fun newMapper65(
        prgBanks8k: Int = 32,
        chrBanks1k: Int = 8,
        mirroring: Header.Mirroring = Header.Mirroring.HORIZONTAL
    ): Mapper65 {
        val pak = testGamePak {
            mapper = 65
            prgKb = prgBanks8k * 8
            chrKb = chrBanks1k
            verticalMirroring = mirroring == Header.Mirroring.VERTICAL
            stampPrg8kBanks(prg)
            stampChr1kBanks(chr)
        }
        return pak.createMapper() as Mapper65
    }


    @Test
    fun `mapper65 is selected for header mapper 65`() {
        assertThat(newMapper65() is Mapper65, equalTo(true))
    }


    @Test
    fun `power-on state is bank 0 at 8000, bank 1 at A000, bank 0xFE mod N at C000, last at E000`() {
        val m = newMapper65(prgBanks8k = 32)
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat(m.cpuRead(0x9FFF).toUnsignedInt(), equalTo(0 xor 0xFF))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(1))
        assertThat(m.cpuRead(0xBFFF).toUnsignedInt(), equalTo(1 xor 0xFF))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(30))
        assertThat(m.cpuRead(0xDFFF).toUnsignedInt(), equalTo(30 xor 0xFF))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(31))
        assertThat(m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(31 xor 0xFF))
    }


    @Test
    fun `8000 write selects the 8KB bank at 8000-9FFF`() {
        val m = newMapper65(prgBanks8k = 32)
        m.cpuWrite(0x8000, 0x07.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(7))
        assertThat(m.cpuRead(0x9FFF).toUnsignedInt(), equalTo(7 xor 0xFF))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(1))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(30))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(31))
    }

    @Test
    fun `A000 write selects the 8KB bank at A000-BFFF`() {
        val m = newMapper65(prgBanks8k = 32)
        m.cpuWrite(0xA000, 0x0A.toSignedByte())
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(10))
        assertThat(m.cpuRead(0xBFFF).toUnsignedInt(), equalTo(10 xor 0xFF))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(30))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(31))
    }

    @Test
    fun `C000 write selects the 8KB bank at C000-DFFF`() {
        val m = newMapper65(prgBanks8k = 32)
        m.cpuWrite(0xC000, 0x05.toSignedByte())
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(5))
        assertThat(m.cpuRead(0xDFFF).toUnsignedInt(), equalTo(5 xor 0xFF))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(1))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(31))
    }

    @Test
    fun `E000-FFFF window is fixed to the last bank - no register can change it`() {
        val m = newMapper65(prgBanks8k = 32)
        for (addr in 0xE000..0xFFFF step 0x100) {
            m.cpuWrite(addr, 0x00.toSignedByte())
        }
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(31))
        assertThat(m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(31 xor 0xFF))
    }

    @Test
    fun `all three PRG registers are independent`() {
        val m = newMapper65(prgBanks8k = 32)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        m.cpuWrite(0xA000, 0x0A.toSignedByte())
        m.cpuWrite(0xC000, 0x0F.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(10))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(15))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(31))
    }

    @Test
    fun `8000-A000-C000 PRG writes decode regardless of low 12 address bits`() {
        val m = newMapper65(prgBanks8k = 32)
        m.cpuWrite(0x8042, 0x03.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        m.cpuWrite(0x8FFF, 0x04.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(4))
        m.cpuWrite(0xA123, 0x06.toSignedByte())
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(6))
        m.cpuWrite(0xACDE, 0x07.toSignedByte())
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(7))
        m.cpuWrite(0xC001, 0x09.toSignedByte())
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(9))
        m.cpuWrite(0xCFFF, 0x0B.toSignedByte())
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(11))
    }

    @Test
    fun `PRG bank numbers larger than prgBankCount wrap modulo`() {
        val m = newMapper65(prgBanks8k = 32)
        m.cpuWrite(0x8000, 0xFF.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(31))
        m.cpuWrite(0xA000, 0x42.toSignedByte())
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(2))
        m.cpuWrite(0xC000, 0x80.toSignedByte())
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `all 32 8KB PRG banks are reachable from the 8000 window`() {
        val m = newMapper65(prgBanks8k = 32)
        for (bank in 0..31) {
            m.cpuWrite(0x8000, bank.toSignedByte())
            assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(bank))
        }
    }


    @Test
    fun `default CHR banks are all 0 across the 8KB window`() {
        val m = newMapper65(chrBanks1k = 8)
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x03FF).toUnsignedInt(), equalTo(0 xor 0xFF))
        assertThat(m.ppuRead(0x1C00).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1FFF).toUnsignedInt(), equalTo(0 xor 0xFF))
    }

    @Test
    fun `B000-B007 each select one 1KB CHR bank`() {
        val m = newMapper65(chrBanks1k = 8)
        for (window in 0..7) {
            m.cpuWrite(0xB000 + window, window.toSignedByte())
        }
        for (window in 0..7) {
            val addr = window * 0x0400
            assertThat(m.ppuRead(addr).toUnsignedInt(), equalTo(window))
            assertThat(m.ppuRead(addr + 0x03FF).toUnsignedInt(), equalTo(window xor 0xFF))
        }
    }

    @Test
    fun `CHR bank writes decode regardless of bits A3-A11 - only A0-A2 select the register`() {
        val m = newMapper65(chrBanks1k = 8)
        m.cpuWrite(0xB105, 0x03.toSignedByte())
        m.cpuWrite(0xBA05, 0x04.toSignedByte())
        m.cpuWrite(0xBFFF, 0x07.toSignedByte())
        assertThat(m.ppuRead(0x1400).toUnsignedInt(), equalTo(4))
        assertThat(m.ppuRead(0x1C00).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `CHR bank writes only affect the target 1KB window`() {
        val m = newMapper65(chrBanks1k = 8)
        m.cpuWrite(0xB001, 0x05.toSignedByte())
        m.cpuWrite(0xB003, 0x06.toSignedByte())
        m.cpuWrite(0xB005, 0x07.toSignedByte())
        m.cpuWrite(0xB007, 0x04.toSignedByte())
        assertThat(m.ppuRead(0x0400).toUnsignedInt(), equalTo(5))
        assertThat(m.ppuRead(0x0C00).toUnsignedInt(), equalTo(6))
        assertThat(m.ppuRead(0x1400).toUnsignedInt(), equalTo(7))
        assertThat(m.ppuRead(0x1C00).toUnsignedInt(), equalTo(4))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x0800).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1800).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `missing CHR ROM falls back to 8KB CHR RAM`() {
        val pak = testGamePak {
            mapper = 65
            prgKb = 32
            chrKb = 0
            verticalMirroring = false
            stampPrg8kBanks(prg)
        }
        val m = pak.createMapper() as Mapper65
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        m.ppuWrite(0x1234, 0xAB.toSignedByte())
        assertThat(m.ppuRead(0x1234).toUnsignedInt(), equalTo(0xAB))
    }


    @Test
    fun `mirroring follows iNES header when 9001 has not been written`() {
        val m = newMapper65(mirroring = Header.Mirroring.HORIZONTAL)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `mirroring follows iNES header (vertical) when 9001 has not been written`() {
        val m = newMapper65(mirroring = Header.Mirroring.VERTICAL)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `bit 7 of 9001 write selects mirroring (0=vert, 1=horiz)`() {
        val m = newMapper65(mirroring = Header.Mirroring.HORIZONTAL)
        m.cpuWrite(0x9001, 0x00.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        m.cpuWrite(0x9001, 0x80.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
        m.cpuWrite(0x9001, 0xFF.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `9001 register decodes regardless of bits A3-A11`() {
        val m = newMapper65(mirroring = Header.Mirroring.VERTICAL)
        m.cpuWrite(0x9001, 0x80.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
        m.cpuWrite(0x9101, 0x00.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        m.cpuWrite(0x9F01, 0x80.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `9000 9002 9007-900F and D000-FFFF writes do not change mirroring or PRG`() {
        val m = newMapper65(mirroring = Header.Mirroring.VERTICAL)
        for (addr in listOf(0x9000, 0x9002, 0x9007, 0x9008, 0x900F,
                            0xD000, 0xD123, 0xDFFF, 0xE000, 0xEFFF, 0xF000, 0xFFFF)) {
            m.cpuWrite(addr, 0xFF.toSignedByte())
        }
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat(m.cpuRead(0xA000).toUnsignedInt(), equalTo(1))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(30))
        assertThat(m.cpuRead(0xE000).toUnsignedInt(), equalTo(31))
    }


    @Test
    fun `no IRQ is pending or asserted at power-on`() {
        val m = newMapper65()
        assertThat(m.isIrqPending(), equalTo(false))
    }

    @Test
    fun `9003 bit 7 enables the counter, counter decrements once per CPU cycle`() {
        val m = newMapper65()
        m.cpuWrite(0x9005, 0x00.toSignedByte())
        m.cpuWrite(0x9006, 0x05.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x80.toSignedByte())
        assertThat(m.isIrqPending(), equalTo(false))
        repeat(4) { m.tickCpuCycle() }
        assertThat(m.isIrqPending(), equalTo(false))
        m.tickCpuCycle()
        assertThat(m.isIrqPending(), equalTo(true))
    }

    @Test
    fun `IRQ is one-shot - counter does not wrap and does not re-fire on further cycles`() {
        val m = newMapper65()
        m.cpuWrite(0x9006, 0x02.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x80.toSignedByte())
        m.tickCpuCycle()
        m.tickCpuCycle()
        assertThat(m.isIrqPending(), equalTo(true))
        repeat(100) { m.tickCpuCycle() }
        assertThat("counter still at 0 (no wrap)", m.snapshot().irqState!!["irqCounter"] as Int, equalTo(0))
        assertThat("IRQ is still pending from the original fire", m.isIrqPending(), equalTo(true))
    }

    @Test
    fun `writing 9003 acknowledges a pending IRQ`() {
        val m = newMapper65()
        m.cpuWrite(0x9006, 0x01.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x80.toSignedByte())
        m.tickCpuCycle()
        assertThat(m.isIrqPending(), equalTo(true))
        m.cpuWrite(0x9003, 0x80.toSignedByte())
        assertThat(m.isIrqPending(), equalTo(false))
    }

    @Test
    fun `writing 9004 reloads the counter and also acknowledges a pending IRQ`() {
        val m = newMapper65()
        m.cpuWrite(0x9006, 0x01.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x80.toSignedByte())
        m.tickCpuCycle()
        assertThat(m.isIrqPending(), equalTo(true))
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        assertThat(m.isIrqPending(), equalTo(false))
        assertThat(m.snapshot().irqState!!["irqCounter"] as Int, equalTo(1))
    }

    @Test
    fun `9005 and 9006 form a 16-bit reload value`() {
        val m = newMapper65()
        m.cpuWrite(0x9005, 0x12.toSignedByte())
        m.cpuWrite(0x9006, 0x34.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x80.toSignedByte())
        repeat(0x1233) { m.tickCpuCycle() }
        assertThat("IRQ has not fired at count=1", m.isIrqPending(), equalTo(false))
        m.tickCpuCycle()
        assertThat("IRQ fired at count=0", m.isIrqPending(), equalTo(true))
    }

    @Test
    fun `counter is idle when 9003 bit 7 is clear, even with a non-zero reload value`() {
        val m = newMapper65()
        m.cpuWrite(0x9006, 0x10.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x00.toSignedByte())
        repeat(100) { m.tickCpuCycle() }
        assertThat(m.isIrqPending(), equalTo(false))
        assertThat("counter never moved from its loaded value",
                   m.snapshot().irqState!!["irqCounter"] as Int, equalTo(0x10))
    }

    @Test
    fun `9004 reload does not require a preceding 9003 enable - the chip latches the value`() {
        val m = newMapper65()
        m.cpuWrite(0x9006, 0x04.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x80.toSignedByte())
        m.tickCpuCycle()
        m.tickCpuCycle()
        m.tickCpuCycle()
        assertThat(m.isIrqPending(), equalTo(false))
        m.tickCpuCycle()
        assertThat(m.isIrqPending(), equalTo(true))
    }


    @Test
    fun `saveState then loadState round-trips PRG CHR mirroring and IRQ state`() {
        val m = newMapper65(prgBanks8k = 32, chrBanks1k = 8, mirroring = Header.Mirroring.VERTICAL)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        m.cpuWrite(0xA000, 0x0A.toSignedByte())
        m.cpuWrite(0xC000, 0x0F.toSignedByte())
        m.cpuWrite(0xB002, 0x04.toSignedByte())
        m.cpuWrite(0xB005, 0x06.toSignedByte())
        m.cpuWrite(0x9001, 0x80.toSignedByte())
        m.cpuWrite(0x9005, 0x12.toSignedByte())
        m.cpuWrite(0x9006, 0x34.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x80.toSignedByte())

        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = newMapper65(prgBanks8k = 32, chrBanks1k = 8, mirroring = Header.Mirroring.VERTICAL)
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }

        assertThat(fresh.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        assertThat(fresh.cpuRead(0xA000).toUnsignedInt(), equalTo(10))
        assertThat(fresh.cpuRead(0xC000).toUnsignedInt(), equalTo(15))
        assertThat(fresh.cpuRead(0xE000).toUnsignedInt(), equalTo(31))
        assertThat(fresh.ppuRead(0x0800).toUnsignedInt(), equalTo(4))
        assertThat(fresh.ppuRead(0x1400).toUnsignedInt(), equalTo(6))
        assertThat(fresh.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
        val irq = fresh.snapshot().irqState!!
        assertThat(irq["irqEnabled"] as Int, equalTo(1))
        assertThat(irq["irqCounter"] as Int, equalTo(0x1234))
        assertThat(irq["irqReloadValue"] as Int, equalTo(0x1234))
    }

    @Test
    fun `saveState round-trips CHR RAM when present`() {
        val pak = testGamePak {
            mapper = 65
            prgKb = 16
            chrKb = 0
            verticalMirroring = false
            stampPrg8kBanks(prg)
        }
        val m = pak.createMapper() as Mapper65
        m.ppuWrite(0x0123, 0x77.toSignedByte())
        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = pak.createMapper() as Mapper65
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }
        assertThat(fresh.ppuRead(0x0123).toUnsignedInt(), equalTo(0x77))
    }


    @Test
    fun `snapshot reflects all banking and IRQ state`() {
        val m = newMapper65(prgBanks8k = 32, chrBanks1k = 8, mirroring = Header.Mirroring.VERTICAL)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        m.cpuWrite(0xA000, 0x0A.toSignedByte())
        m.cpuWrite(0xC000, 0x0F.toSignedByte())
        m.cpuWrite(0xB003, 0x06.toSignedByte())
        m.cpuWrite(0x9001, 0x00.toSignedByte())
        m.cpuWrite(0x9005, 0xAB.toSignedByte())
        m.cpuWrite(0x9006, 0xCD.toSignedByte())
        m.cpuWrite(0x9004, 0x00.toSignedByte())
        m.cpuWrite(0x9003, 0x80.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.mapperId, equalTo(65))
        assertThat(snap.banks["prgBank0"], equalTo(5))
        assertThat(snap.banks["prgBank1"], equalTo(10))
        assertThat(snap.banks["prgBank2"], equalTo(15))
        assertThat(snap.banks["chrBank3"], equalTo(6))
        assertThat(snap.registers["horizontalMirroring"], equalTo(0))
        val irq = snap.irqState!!
        assertThat(irq["irqEnabled"] as Int, equalTo(1))
        assertThat(irq["irqCounter"] as Int, equalTo(0xABCD))
        assertThat(irq["irqReloadValue"] as Int, equalTo(0xABCD))
        assertThat(irq["irqPending"] as Int, equalTo(0))
    }
}
