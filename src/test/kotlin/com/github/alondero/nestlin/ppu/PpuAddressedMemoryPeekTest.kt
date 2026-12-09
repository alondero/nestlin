package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.toSignedByte
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PpuAddressedMemoryPeekTest {

    @Test
    fun `peek of write-only registers returns the open-bus value, not the backing field`() {
        val ppu = PpuAddressedMemory()
        ppu[0] = 0x80.toSignedByte()
        ppu[1] = 0x1E.toSignedByte()
        ppu.oamAddress = 0x12

        assertThat(ppu.peek(0), equalTo(0x1E.toSignedByte()))
        assertThat(ppu.peek(1), equalTo(0x1E.toSignedByte()))
        assertThat(ppu.peek(3), equalTo(0x1E.toSignedByte()))
    }

    @Test
    fun `peek of status does not clear the vblank flag or nmi latch`() {
        val ppu = PpuAddressedMemory()
        ppu.setVBlank()

        val peeked = ppu.peek(2)

        assertThat(ppu.status.register.toInt() and 0x80, equalTo(0x80))
        assertThat(peeked.toInt() and 0x80, equalTo(0x80))
        assertThat(ppu.status.vBlankStarted(), equalTo(true))
        assertThat(ppu.nmiOccurred, equalTo(true))
    }

    @Test
    fun `peek of status does not reset the write toggle`() {
        val ppu = PpuAddressedMemory()
        ppu[6] = 0x21.toSignedByte()

        ppu.peek(2)

        ppu[6] = 0x08.toSignedByte()
        assertThat(ppu.vRamAddress.asAddress(), equalTo(0x2108))
    }

    @Test
    fun `peek of data returns the read buffer without incrementing VRAM`() {
        val ppu = PpuAddressedMemory()
        ppu[6] = 0x24.toSignedByte()
        ppu[6] = 0x00.toSignedByte()
        val addrBefore = ppu.vRamAddress.asAddress()

        ppu.peek(7)
        ppu.peek(7)

        assertThat(ppu.vRamAddress.asAddress(), equalTo(addrBefore))
    }
}
