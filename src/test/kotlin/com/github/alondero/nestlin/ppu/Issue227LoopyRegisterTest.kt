package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.toSignedByte
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Issue227LoopyRegisterTest {


    @Test
    fun `first $2006 write clears stale fine Y bit 2 from a prior $2005`() {
        val ppu = PpuAddressedMemory()
        ppu[5] = 0x07.toSignedByte()
        ppu[5] = 0xE7.toSignedByte()

        ppu[6] = 0x00.toSignedByte()

        assertThat("bit 14 of t forced zero", ppu.tempVRamAddress.fineYScroll, equalTo(0))
    }


    @Test
    fun `coarse Y 30 advances to 31 on next increment, no toggle`() {
        val addr = VramAddress()
        addr.coarseYScroll = 30
        addr.fineYScroll = 7
        addr.verticalNameTable = false

        addr.incrementVerticalPosition()

        assertThat("30 should advance to 31", addr.coarseYScroll, equalTo(31))
        assertThat("30 -> 31 must NOT toggle nametable", addr.verticalNameTable, equalTo(false))
    }

    @Test
    fun `coarse Y 31 wraps to 0 on next increment, no toggle`() {
        val addr = VramAddress()
        addr.coarseYScroll = 31
        addr.fineYScroll = 7
        addr.verticalNameTable = false

        addr.incrementVerticalPosition()

        assertThat("31 should wrap to 0", addr.coarseYScroll, equalTo(0))
        assertThat("31 -> 0 must NOT toggle nametable", addr.verticalNameTable, equalTo(false))
    }

    @Test
    fun `coarse Y 29 wraps to 0 with vertical nametable toggle`() {
        val addr = VramAddress()
        addr.coarseYScroll = 29
        addr.fineYScroll = 7
        addr.verticalNameTable = false

        addr.incrementVerticalPosition()

        assertThat("29 should wrap to 0", addr.coarseYScroll, equalTo(0))
        assertThat("29 -> 0 MUST toggle nametable", addr.verticalNameTable, equalTo(true))
    }

    @Test
    fun `normal coarse Y 28 advances to 29 with no wrap or toggle`() {
        val addr = VramAddress()
        addr.coarseYScroll = 28
        addr.fineYScroll = 7
        addr.verticalNameTable = false

        addr.incrementVerticalPosition()

        assertThat("28 should advance to 29", addr.coarseYScroll, equalTo(29))
        assertThat("28 -> 29 must NOT toggle", addr.verticalNameTable, equalTo(false))
    }


    @Test
    fun `palette read fills the read buffer with the nametable under the palette`() {
        val ppu = PpuAddressedMemory()
        ppu.ppuInternalMemory[0x2F00] = 0xAB.toSignedByte()
        ppu.ppuInternalMemory[0x3F00] = 0x21.toSignedByte()

        ppu[6] = 0x3F.toSignedByte()
        ppu[6] = 0x00.toSignedByte()

        val paletteValue = ppu[7]
        assertThat("palette returned immediately", paletteValue, equalTo(0x21.toSignedByte()))

        ppu[6] = 0x20.toSignedByte()
        ppu[6] = 0x00.toSignedByte()

        val buffered = ppu[7]
        assertThat("buffer held nametable-under-palette", buffered, equalTo(0xAB.toSignedByte()))
    }


    @Test
    fun `sprite evaluation starts at the current OAMADDR not sprite 0`() {
        val memory = Memory()
        val ppu = Ppu(memory)

        val chr = ByteArray(0x2000)
        for (i in 0..7) {
            chr[i] = 0xFF.toSignedByte()
            chr[8 + i] = 0xFF.toSignedByte()
        }
        memory.ppuAddressedMemory.ppuInternalMemory.loadChrRom(chr)

        memory.ppuAddressedMemory.ppuInternalMemory[0x3F11] = 0x30.toSignedByte()
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F10] = 0x10.toSignedByte()

        for (addr in 0x2000..0x23BF) memory.ppuAddressedMemory.ppuInternalMemory[addr] = 0x00.toSignedByte()
        for (addr in 0x23C0..0x23FF) memory.ppuAddressedMemory.ppuInternalMemory[addr] = 0x00.toSignedByte()

        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        for (i in 0..8) {
            oam[i * 4 + 0] = 99.toSignedByte()
            oam[i * 4 + 1] = 0x00.toSignedByte()
            oam[i * 4 + 2] = 0x00.toSignedByte()
            oam[i * 4 + 3] = if (i == 0) 10.toSignedByte() else 200.toSignedByte()
        }
        for (i in 9 until 64) oam[i * 4] = 0xF0.toSignedByte()

        memory.ppuAddressedMemory.oamAddress = 4.toSignedByte()

        memory.ppuAddressedMemory.mask.register = 0b0001_1000.toByte()

        var guard = 4 * 89342
        while (guard-- > 0) ppu.tick()

        assertThat("sprite-0 hit must not fire when OAMADDR rotates sprite 0 out",
            memory.ppuAddressedMemory.status.sprite0Hit(), equalTo(false))
    }

    @Test
    fun `sprite evaluation with OAMADDR 0 puts sprite 0 in secondary OAM and triggers hit`() {
        val memory = Memory()
        val ppu = Ppu(memory)

        val chr = ByteArray(0x2000)
        for (i in 0..7) {
            chr[i] = 0xFF.toSignedByte()
            chr[8 + i] = 0xFF.toSignedByte()
        }
        memory.ppuAddressedMemory.ppuInternalMemory.loadChrRom(chr)
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F11] = 0x30.toSignedByte()
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F10] = 0x10.toSignedByte()
        for (addr in 0x2000..0x23BF) memory.ppuAddressedMemory.ppuInternalMemory[addr] = 0x00.toSignedByte()
        for (addr in 0x23C0..0x23FF) memory.ppuAddressedMemory.ppuInternalMemory[addr] = 0x00.toSignedByte()

        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        for (i in 0..8) {
            oam[i * 4 + 0] = 99.toSignedByte()
            oam[i * 4 + 1] = 0x00.toSignedByte()
            oam[i * 4 + 2] = 0x00.toSignedByte()
            oam[i * 4 + 3] = if (i == 0) 10.toSignedByte() else 200.toSignedByte()
        }
        for (i in 9 until 64) oam[i * 4] = 0xF0.toSignedByte()

        memory.ppuAddressedMemory.oamAddress = 0.toSignedByte()
        memory.ppuAddressedMemory.mask.register = 0b0001_1000.toByte()

        var guard = 4 * 89342
        while (!memory.ppuAddressedMemory.status.sprite0Hit() && guard > 0) {
            ppu.tick()
            guard--
        }
        check(guard > 0) { "sprite-0 hit was not observed before the timeout" }

        assertThat("sprite-0 hit must fire when sprite 0 is in secondary OAM",
            memory.ppuAddressedMemory.status.sprite0Hit(), equalTo(true))
    }


    @Test
    fun `horizontal scroll is copied from t to v at dot 257 not at cycle 0`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.mask.register = 0b0000_1000.toByte()
        memory.ppuAddressedMemory.tempVRamAddress.coarseXScroll = 10

        var guard = 4 * 89342
        while (guard-- > 0) {
            ppu.tick()
            if (ppu.currentScanline == ppu.region.preRenderScanline && ppu.currentCycle == 257) break
        }
        require(guard > 0) { "never reached pre-render cycle 257" }

        assertThat("v.coarseX reflects t.coarseX from pre-render dot-257 copy",
            memory.ppuAddressedMemory.vRamAddress.coarseXScroll, equalTo(10))
    }

    @Test
    fun `dot-257 copy preserves v coarse X across a scanline with no $2005 writes`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.mask.register = 0b0000_1000.toByte()
        memory.ppuAddressedMemory.tempVRamAddress.coarseXScroll = 5

        var guard = 4 * 89342
        while (guard-- > 0) {
            ppu.tick()
            if (ppu.currentScanline == ppu.region.preRenderScanline && ppu.currentCycle == 257) break
        }
        require(guard > 0)
        assertThat("v.coarseX = 5 immediately after pre-render dot-257 copy",
            memory.ppuAddressedMemory.vRamAddress.coarseXScroll, equalTo(5))

        while (guard-- > 0) {
            ppu.tick()
            if (ppu.currentScanline == 0 && ppu.currentCycle == 257) break
        }
        require(guard > 0)
        assertThat("dot-257 copy at scanline 0 cycle 257 leaves v.coarseX = 5",
            memory.ppuAddressedMemory.vRamAddress.coarseXScroll, equalTo(5))
    }


    @Test
    fun `$2002 read returns open-bus decay in low 5 bits, not status register`() {
        val ppu = PpuAddressedMemory()
        ppu[0] = 0xAB.toSignedByte()
        val result = ppu[2]
        assertThat("low 5 bits = open bus (0xAB & 0x1F)",
            result.toInt() and 0x1F, equalTo(0x0B))
    }

    @Test
    fun `$2002 read updates the open-bus decay to the next register write`() {
        val ppu = PpuAddressedMemory()
        ppu[0] = 0xFF.toSignedByte()
        assertThat(ppu[2].toInt() and 0x1F, equalTo(0x1F))

        ppu[1] = 0x00.toSignedByte()
        assertThat(ppu[2].toInt() and 0x1F, equalTo(0x00))
    }

    @Test
    fun `$2002 read still exposes status bits 5 to 7 correctly`() {
        val ppu = PpuAddressedMemory()
        ppu[0] = 0xAB.toSignedByte()
        ppu.status.register = 0b1110_0000.toSignedByte()
        val result = ppu[2]
        assertThat("bit 7 = vblank", (result.toInt() shr 7) and 1, equalTo(1))
        assertThat("bit 6 = sprite 0 hit", (result.toInt() shr 6) and 1, equalTo(1))
        assertThat("bit 5 = sprite overflow", (result.toInt() shr 5) and 1, equalTo(1))
    }
}
