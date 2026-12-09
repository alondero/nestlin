package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.ppu.PpuInternalMemory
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

class Mapper19Test {


    @Test
    fun `mapper19 is selected for header mapper 19`() {
        val gp = testGamePak {
            mapper = 19
            prgKb = 128
            chrKb = 64
        }
        assertThat(gp.createMapper() is Mapper19, equalTo(true))
    }


    @Test
    fun `defaults to prg bank 0 at 8000, 0 at A000, 0 at C000, last at E000`() {
        val m = newN163(prgKb = 128)
        assertThat("8000 = 8KB bank 0", m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat("A000 = 8KB bank 0", m.cpuRead(0xA000).toUnsignedInt(), equalTo(0))
        assertThat("C000 = 8KB bank 0", m.cpuRead(0xC000).toUnsignedInt(), equalTo(0))
        assertThat("E000 = last 8KB bank (15)", m.cpuRead(0xE000).toUnsignedInt(), equalTo(15))
    }

    @Test
    fun `E000 write low 6 bits select PRG bank 0 at 8000`() {
        val m = newN163(prgKb = 128)
        m.cpuWrite(0xE000, 0x05.toSignedByte())
        assertThat("8000 = 8KB bank 5", m.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        assertThat("A000 still bank 0", m.cpuRead(0xA000).toUnsignedInt(), equalTo(0))
        assertThat("C000 still bank 0", m.cpuRead(0xC000).toUnsignedInt(), equalTo(0))
        assertThat("E000 still last (15)", m.cpuRead(0xE000).toUnsignedInt(), equalTo(15))
    }

    @Test
    fun `E800 write low 6 bits select PRG bank 1 at A000`() {
        val m = newN163(prgKb = 128)
        m.cpuWrite(0xE800, 0x07.toSignedByte())
        assertThat("A000 = 8KB bank 7", m.cpuRead(0xA000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `F000 write low 6 bits select PRG bank 2 at C000`() {
        val m = newN163(prgKb = 128)
        m.cpuWrite(0xF000, 0x09.toSignedByte())
        assertThat("C000 = 8KB bank 9", m.cpuRead(0xC000).toUnsignedInt(), equalTo(9))
    }

    @Test
    fun `E000 write high 2 bits do not select a bank`() {
        val m = newN163(prgKb = 128)
        m.cpuWrite(0xE000, 0xC5.toSignedByte())
        assertThat("8000 = 8KB bank 5 (high bits ignored)", m.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
    }

    @Test
    fun `prg bank numbers larger than the bank count wrap modulo`() {
        val m = newN163(prgKb = 128)
        m.cpuWrite(0xE000, 0x42.toSignedByte())
        assertThat("8000 = 8KB bank 2", m.cpuRead(0x8000).toUnsignedInt(), equalTo(2))
    }

    @Test
    fun `E000-FFFF is always the last 8KB bank`() {
        val m = newN163(prgKb = 128)
        m.cpuWrite(0xE000, 0x05.toSignedByte())
        m.cpuWrite(0xE800, 0x06.toSignedByte())
        m.cpuWrite(0xF000, 0x07.toSignedByte())
        assertThat("E000 = last 8KB bank (15)", m.cpuRead(0xE000).toUnsignedInt(), equalTo(15))
        assertThat("FFFF = 0 (only byte 0 of last 8KB is stamped)", m.cpuRead(0xFFFF).toUnsignedInt(), equalTo(0))
    }


    @Test
    fun `defaults to chr bank 0 in all 8 1KB windows`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        for (i in 0 until 8) {
            assertThat("CHR bank $i default", m.ppuRead(i * 0x0400).toUnsignedInt(), equalTo(0))
        }
    }

    @Test
    fun `8000 write sets CHR bank 0 in 0000 window`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        assertThat("ppu 0000 = 1KB page 5", m.ppuRead(0x0000).toUnsignedInt(), equalTo(5))
        assertThat("ppu 0400 unchanged (still bank 0)", m.ppuRead(0x0400).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `8000-9800 writes set CHR banks 0-3 in 0000-0FFF`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0x8000, 0x01.toSignedByte())
        m.cpuWrite(0x8800, 0x02.toSignedByte())
        m.cpuWrite(0x9000, 0x03.toSignedByte())
        m.cpuWrite(0x9800, 0x04.toSignedByte())
        assertThat("0000 = page 1", m.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
        assertThat("0400 = page 2", m.ppuRead(0x0400).toUnsignedInt(), equalTo(2))
        assertThat("0800 = page 3", m.ppuRead(0x0800).toUnsignedInt(), equalTo(3))
        assertThat("0C00 = page 4", m.ppuRead(0x0C00).toUnsignedInt(), equalTo(4))
    }

    @Test
    fun `A000-B800 writes set CHR banks 4-7 in 1000-1FFF`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xA000, 0x05.toSignedByte())
        m.cpuWrite(0xA800, 0x06.toSignedByte())
        m.cpuWrite(0xB000, 0x07.toSignedByte())
        m.cpuWrite(0xB800, 0x07.toSignedByte())
        assertThat("1000 = page 5", m.ppuRead(0x1000).toUnsignedInt(), equalTo(5))
        assertThat("1400 = page 6", m.ppuRead(0x1400).toUnsignedInt(), equalTo(6))
        assertThat("1800 = page 7", m.ppuRead(0x1800).toUnsignedInt(), equalTo(7))
        assertThat("1C00 = page 7 (last 1KB of 8KB CHR)", m.ppuRead(0x1C00).toUnsignedInt(), equalTo(7))
    }


    @Test
    fun `0KB CHR creates CHR-RAM and writes are visible on read`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0x8000, 0x00.toSignedByte())
        m.ppuWrite(0x0050, 0xAB.toSignedByte())
        assertThat("PPU \$0050 reflects write", m.ppuRead(0x0050).toUnsignedInt(), equalTo(0xAB))
    }


    @Test
    fun `CHR bank value with bit 7 set routes to the extended CHR-RAM nametable`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0x8000, 0xE0.toSignedByte())
        m.cpuWrite(0x9000, 0x05.toSignedByte())
        assertThat("PPU \$0000 (NT-mode) reads from extended CHR-RAM (fresh = 0)",
            m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat("PPU \$0800 (chr bank 5) still works",
            m.ppuRead(0x0800).toUnsignedInt(), equalTo(5))
    }

    @Test
    fun `E800 bit 6 (lowChrNtMode) disables nametable extension on 8000-9FFF range`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xE800, 0x40.toSignedByte())
        m.cpuWrite(0x8000, 0xE0.toSignedByte())
        val snap = m.snapshot()
        val chrBank0 = snap.banks["chrBank0"] ?: 0
        assertThat("chrBank0 stored as plain CHR bank (no nt sentinel)",
            chrBank0 and 0x100, equalTo(0))
    }


    @Test
    fun `CHR bank 0 in NT mode bit 0 = 0 reads from extended CHR-RAM NT A slot`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0x8000, 0xE0.toSignedByte())
        m.ppuWrite(0x0050, 0xAB.toSignedByte())
        assertThat("PPU \$0050 reads back 0xAB from NT A slot",
            m.ppuRead(0x0050).toUnsignedInt(), equalTo(0xAB))
    }

    @Test
    fun `CHR bank 0 in NT mode bit 0 = 1 reads from extended CHR-RAM NT B slot`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0x8000, 0xE1.toSignedByte())
        m.ppuWrite(0x0100, 0xCD.toSignedByte())
        assertThat("PPU \$0100 reads back 0xCD from NT B slot",
            m.ppuRead(0x0100).toUnsignedInt(), equalTo(0xCD))
        m.cpuWrite(0x8000, 0xE0.toSignedByte())
        m.ppuWrite(0x0100, 0x11.toSignedByte())
        assertThat("PPU \$0100 with NT A reads 0x11 (independent from NT B)",
            m.ppuRead(0x0100).toUnsignedInt(), equalTo(0x11))
        m.cpuWrite(0x8000, 0xE1.toSignedByte())
        assertThat("PPU \$0100 with NT B still reads 0xCD (unaffected)",
            m.ppuRead(0x0100).toUnsignedInt(), equalTo(0xCD))
    }

    @Test
    fun `CHR bank 8 in NT mode redirects PPU 2000 reads to NT A extended CHR-RAM`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0xC000, 0xE0.toSignedByte())
        assertThat("readNametableOverride(\$2000) returns the NT slot byte",
            m.readNametableOverride(0x2000)?.toUnsignedInt(), equalTo(0))
        assertThat("readNametableOverride(\$2001) reads from extended CHR-RAM",
            m.readNametableOverride(0x2001)?.toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `writeNametableOverride writes to extended CHR-RAM when bank 8 is in NT mode`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0xC000, 0xE0.toSignedByte())
        val consumed = m.writeNametableOverride(0x2050, 0xAB.toSignedByte())
        assertThat("writeNametableOverride returns true (consumed) when bank 8 is NT",
            consumed, equalTo(true))
        assertThat("readNametableOverride(\$2050) reads back 0xAB",
            m.readNametableOverride(0x2050)?.toUnsignedInt(), equalTo(0xAB))
    }

    @Test
    fun `writeNametableOverride is no-op when bank 8 is NOT in NT mode`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0xC000, 0x05.toSignedByte())
        val consumed = m.writeNametableOverride(0x2050, 0xAB.toSignedByte())
        assertThat("writeNametableOverride returns false (passthrough) when bank 8 is not NT",
            consumed, equalTo(false))
        assertThat("readNametableOverride returns null (passthrough)",
            m.readNametableOverride(0x2050), equalTo(null))
    }

    @Test
    fun `CHR bank 0 in NT mode and CHR bank 8 in NT mode see the same extended CHR-RAM byte`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0x8000, 0xE0.toSignedByte())
        m.cpuWrite(0xC000, 0xE0.toSignedByte())
        m.ppuWrite(0x0080, 0x77.toSignedByte())
        assertThat("PPU \$2080 (NT side) reflects the CHR-side write",
            m.readNametableOverride(0x2080)?.toUnsignedInt(), equalTo(0x77))
        m.writeNametableOverride(0x2090, 0x88.toSignedByte())
        assertThat("PPU \$0090 (CHR side) reflects the NT-side write",
            m.ppuRead(0x0090).toUnsignedInt(), equalTo(0x88))
    }

    @Test
    fun `CHR bank 4 in NT mode bit 0 = 0 reads from extended CHR-RAM NT A slot`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0xA000, 0xE0.toSignedByte())
        m.ppuWrite(0x1050, 0xEE.toSignedByte())
        assertThat("PPU \$1050 (bank 4 NT mode) reads back 0xEE from NT A slot",
            m.ppuRead(0x1050).toUnsignedInt(), equalTo(0xEE))
    }


    @Test
    fun `PRG-RAM reads return 0 by default (uninitialised)`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        assertThat("$6000 default", m.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `PRG-RAM writes are allowed when F800 bit 6 (global WE) is set and bit 0 (page 0 protect) is clear`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xF800, 0x40.toSignedByte())
        m.cpuWrite(0x6000, 0x42.toSignedByte())
        m.cpuWrite(0x7FFF, 0x99.toSignedByte())
        assertThat("read 6000", m.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
        assertThat("read 7FFF", m.cpuRead(0x7FFF).toUnsignedInt(), equalTo(0x99))
    }

    @Test
    fun `PRG-RAM writes are blocked when F800 bit 6 (global WE) is clear`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xF800, 0x00.toSignedByte())
        m.cpuWrite(0x6000, 0x42.toSignedByte())
        assertThat("read 6000 (write was dropped)", m.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `PRG-RAM per-page write-protect bit 0 protects 6000-67FF only`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xF800, (0x40 or 0x01).toSignedByte())
        m.cpuWrite(0x6000, 0xAA.toSignedByte())
        m.cpuWrite(0x6800, 0xBB.toSignedByte())
        m.cpuWrite(0x7000, 0xCC.toSignedByte())
        m.cpuWrite(0x7800, 0xDD.toSignedByte())
        assertThat("page 0 (6000) write dropped", m.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
        assertThat("page 1 (6800) write landed", m.cpuRead(0x6800).toUnsignedInt(), equalTo(0xBB))
        assertThat("page 2 (7000) write landed", m.cpuRead(0x7000).toUnsignedInt(), equalTo(0xCC))
        assertThat("page 3 (7800) write landed", m.cpuRead(0x7800).toUnsignedInt(), equalTo(0xDD))
    }


    @Test
    fun `F800 sets the address-port cursor and 4800 writes go there`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xF800, 0x40.toSignedByte())
        m.cpuWrite(0x4800, 0x11.toSignedByte())
        assertThat("read 4800 returns internal RAM[0x40]",
            m.cpuRead(0x4800).toUnsignedInt(), equalTo(0x11))
    }

    @Test
    fun `F800 bit 7 enables data-port auto-increment`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xF800, (0x40 or 0x80).toSignedByte())
        m.cpuWrite(0x4800, 0x11.toSignedByte())
        m.cpuWrite(0x4800, 0x22.toSignedByte())
        m.cpuWrite(0xF800, 0x40.toSignedByte())
        assertThat("byte 0x40 still 0x11", m.cpuRead(0x4800).toUnsignedInt(), equalTo(0x11))
        m.cpuWrite(0xF800, 0x41.toSignedByte())
        assertThat("byte 0x41 was incremented to 0x22", m.cpuRead(0x4800).toUnsignedInt(), equalTo(0x22))
    }


    @Test
    fun `IRQ counter is not pending after power-on`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        assertThat(m.isIrqPending(), equalTo(false))
    }

    @Test
    fun `IRQ fires when low 15 bits reach 0x7FFF with bit 15 set`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0x5800, 0x80.toSignedByte())
        m.cpuWrite(0x5000, 0x00.toSignedByte())
        assertThat("not pending right after load", m.isIrqPending(), equalTo(false))
        repeat(0x7FFF) { m.tickCpuCycle() }
        assertThat("pending after 32767 ticks (counter landed at 0xFFFF)",
            m.isIrqPending(), equalTo(true))
    }

    @Test
    fun `IRQ does not fire while bit 15 (enable) is clear`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0x5800, 0x00.toSignedByte())
        m.cpuWrite(0x5000, 0x7F.toSignedByte())
        repeat(10000) { m.tickCpuCycle() }
        assertThat("still not pending (bit 15 clear)", m.isIrqPending(), equalTo(false))
    }

    @Test
    fun `5000 write clears a pending IRQ without changing the counter`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0x5800, 0x80.toSignedByte())
        m.cpuWrite(0x5000, 0x00.toSignedByte())
        repeat(0x7FFF) { m.tickCpuCycle() }
        assertThat("pending before clear", m.isIrqPending(), equalTo(true))
        m.cpuWrite(0x5000, 0x00.toSignedByte())
        assertThat("cleared after 5000 write", m.isIrqPending(), equalTo(false))
    }

    @Test
    fun `5800 write clears a pending IRQ`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0x5800, 0x80.toSignedByte())
        m.cpuWrite(0x5000, 0x00.toSignedByte())
        repeat(0x7FFF) { m.tickCpuCycle() }
        assertThat("pending before clear", m.isIrqPending(), equalTo(true))
        m.cpuWrite(0x5800, 0x80.toSignedByte())
        assertThat("cleared after 5800 write", m.isIrqPending(), equalTo(false))
    }


    @Test
    fun `save then load restores all banking and IRQ state`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xE000, 0x05.toSignedByte())
        m.cpuWrite(0xE800, (0x40 or 0x03).toSignedByte())
        m.cpuWrite(0xF000, 0x09.toSignedByte())
        m.cpuWrite(0x8000, 0x02.toSignedByte())
        m.cpuWrite(0xA000, 0x04.toSignedByte())
        m.cpuWrite(0xF800, (0x40 or 0x01).toSignedByte())
        m.cpuWrite(0x6800, 0x77.toSignedByte())
        m.cpuWrite(0x5800, 0x80.toSignedByte())
        m.cpuWrite(0x5000, 0x00.toSignedByte())
        repeat(100) { m.tickCpuCycle() }

        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        m.saveState(out)
        out.flush()
        val bytes = baos.toByteArray()

        val m2 = newN163(prgKb = 128, chrKb = 8)
        val inp = DataInputStream(ByteArrayInputStream(bytes))
        m2.loadState(inp)

        assertThat("prgBank0 restored", m2.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        assertThat("prgBank1 restored", m2.cpuRead(0xA000).toUnsignedInt(), equalTo(3))
        assertThat("prgBank2 restored", m2.cpuRead(0xC000).toUnsignedInt(), equalTo(9))
        assertThat("chrBank0 restored", m2.ppuRead(0x0000).toUnsignedInt(), equalTo(2))
        assertThat("chrBank4 restored", m2.ppuRead(0x1000).toUnsignedInt(), equalTo(4))
        assertThat("prgRam page 1 restored", m2.cpuRead(0x6800).toUnsignedInt(), equalTo(0x77))
        val snap = m2.snapshot()
        val irqCounterValue = (snap.irqState?.get("irqCounter") as? Int) ?: 0
        assertThat("IRQ counter restored (high bit preserved)",
            irqCounterValue and 0x8000, equalTo(0x8000))
    }

    @Test
    fun `version-byte load rejects a save with an unknown version`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        out.writeByte(99)
        out.flush()
        val inp = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        val ex = org.junit.jupiter.api.Assertions.assertThrows(
            com.github.alondero.nestlin.SaveState.IncompatibleSaveStateException::class.java
        ) { m.loadState(inp) }
        assertThat("error message names the mapper",
            ex.message!!.contains("Mapper19"), equalTo(true))
    }

    @Test
    fun `extended CHR-RAM survives save and load round-trip`() {
        val m = newN163(prgKb = 128, chrKb = 0)
        m.cpuWrite(0x8000, 0xE0.toSignedByte())
        m.cpuWrite(0xA000, 0xE1.toSignedByte())
        m.cpuWrite(0xC000, 0xE0.toSignedByte())
        m.cpuWrite(0xC800, 0xE1.toSignedByte())
        m.ppuWrite(0x0005, 0x11.toSignedByte())
        m.ppuWrite(0x03FF, 0x22.toSignedByte())
        m.writeNametableOverride(0x240A, 0x33.toSignedByte())

        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        m.saveState(out)
        out.flush()
        val bytes = baos.toByteArray()

        val m2 = newN163(prgKb = 128, chrKb = 0)
        val inp = DataInputStream(ByteArrayInputStream(bytes))
        m2.loadState(inp)

        assertThat("NT A offset 5 restored",
            m2.ppuRead(0x0005).toUnsignedInt(), equalTo(0x11))
        assertThat("NT A offset 0x3FF restored",
            m2.ppuRead(0x03FF).toUnsignedInt(), equalTo(0x22))
        assertThat("NT B offset 0xA restored (via readNametableOverride)",
            m2.readNametableOverride(0x240A)?.toUnsignedInt(), equalTo(0x33))
        assertThat("NT A offset 0 untouched",
            m2.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
    }


    @Test
    fun `snapshot reports the mapper id, prg banks, chr banks, and irq state`() {
        val m = newN163(prgKb = 128, chrKb = 8)
        m.cpuWrite(0xE000, 0x05.toSignedByte())
        m.cpuWrite(0x8000, 0x03.toSignedByte())
        val snap = m.snapshot()
        assertThat("mapperId", snap.mapperId, equalTo(19))
        assertThat("prgBank0", snap.banks["prgBank0"], equalTo(5))
        assertThat("chrBank0", snap.banks["chrBank0"], equalTo(3))
    }


    @Test
    fun `end-to-end - PPU 2000 reads hit the mapper's extended CHR-RAM when bank 8 is NT`() {
        // Wiring: same pattern Memory.kt:readCartridge uses. We don't go
        val mapper = newN163(prgKb = 128, chrKb = 0)
        val ppuMem = PpuInternalMemory()
        ppuMem.nametableReadDelegate = PpuInternalMemory.NametableRead { addr -> mapper.readNametableOverride(addr) }
        ppuMem.nametableWriteDelegate = PpuInternalMemory.NametableWrite { addr, v -> mapper.writeNametableOverride(addr, v) }
        mapper.cpuWrite(0xC000, 0xE0.toSignedByte())

        ppuMem[0x2000] = 0x42.toSignedByte()
        assertThat("PPU \$2000 read goes through the override (round-trip)",
            ppuMem[0x2000].toUnsignedInt(), equalTo(0x42))
        assertThat("mapper.readNametableOverride(\$2000) returns 0x42 (owning the byte)",
            mapper.readNametableOverride(0x2000)?.toUnsignedInt(), equalTo(0x42))
    }

    @Test
    fun `end-to-end - PPU 2000 reads fall through to CIRAM when bank 8 is NOT NT`() {
        val mapper = newN163(prgKb = 128, chrKb = 0)
        val ppuMem = PpuInternalMemory()
        ppuMem.nametableReadDelegate = PpuInternalMemory.NametableRead { addr -> mapper.readNametableOverride(addr) }
        ppuMem.nametableWriteDelegate = PpuInternalMemory.NametableWrite { addr, v -> mapper.writeNametableOverride(addr, v) }
        mapper.cpuWrite(0xC000, 0x05.toSignedByte())

        ppuMem[0x2000] = 0x42.toSignedByte()
        assertThat("ppu \$2000 reads back 0x42 from CIRAM (no override)",
            ppuMem[0x2000].toUnsignedInt(), equalTo(0x42))
        assertThat("mapper's readNametableOverride(\$2000) is null (no claim)",
            mapper.readNametableOverride(0x2000), equalTo(null))
    }

    @Test
    fun `end-to-end - CHR and NT sides share extended CHR-RAM`() {
        val mapper = newN163(prgKb = 128, chrKb = 0)
        val ppuMem = PpuInternalMemory()
        ppuMem.nametableReadDelegate = PpuInternalMemory.NametableRead { addr -> mapper.readNametableOverride(addr) }
        ppuMem.nametableWriteDelegate = PpuInternalMemory.NametableWrite { addr, v -> mapper.writeNametableOverride(addr, v) }
        mapper.cpuWrite(0x8000, 0xE0.toSignedByte())
        mapper.cpuWrite(0xC000, 0xE0.toSignedByte())

        ppuMem[0x2010] = 0xAB.toSignedByte()
        assertThat("CHR side reads 0xAB written through NT side",
            mapper.ppuRead(0x0010).toUnsignedInt(), equalTo(0xAB))

        mapper.ppuWrite(0x0020, 0xCD.toSignedByte())
        assertThat("NT side reads 0xCD written through CHR side",
            ppuMem[0x2020].toUnsignedInt(), equalTo(0xCD))
    }

    @Test
    fun `end-to-end - bit 0 selects NT A vs NT B (independent slots)`() {
        val mapper = newN163(prgKb = 128, chrKb = 0)
        val ppuMem = PpuInternalMemory()
        ppuMem.nametableReadDelegate = PpuInternalMemory.NametableRead { addr -> mapper.readNametableOverride(addr) }
        ppuMem.nametableWriteDelegate = PpuInternalMemory.NametableWrite { addr, v -> mapper.writeNametableOverride(addr, v) }
        mapper.cpuWrite(0xC000, 0xE0.toSignedByte())
        mapper.cpuWrite(0xC800, 0xE1.toSignedByte())

        ppuMem[0x2010] = 0x11.toSignedByte()
        ppuMem[0x2410] = 0x22.toSignedByte()
        assertThat("NT A reads 0x11 (independent of NT B)",
            ppuMem[0x2010].toUnsignedInt(), equalTo(0x11))
        assertThat("NT B reads 0x22 (independent of NT A)",
            ppuMem[0x2410].toUnsignedInt(), equalTo(0x22))
    }


    private fun newN163(prgKb: Int, chrKb: Int = 8): Mapper19 {
        val gp = testGamePak {
            mapper = 19
            this.prgKb = prgKb
            this.chrKb = chrKb
            stampPrgBanks(windowKb = 8)
            if (chrKb > 0) stampChrBanks(windowKb = 1)
        }
        return gp.createMapper() as Mapper19
    }
}
