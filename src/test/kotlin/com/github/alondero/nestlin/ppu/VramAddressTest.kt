package com.github.alondero.nestlin.ppu

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class VramAddressTest {

    @Test
    fun `vram address computes relative offset for NT0 at 0,0`() {
        val addr = VramAddress()
        addr.fineYScroll = 0
        addr.horizontalNameTable = false
        addr.verticalNameTable = false
        addr.coarseYScroll = 0
        addr.coarseXScroll = 0

        val relative = addr.asAddress()
        assertThat(relative, equalTo(0x0000))
    }

    @Test
    fun `vram address computes relative offset for NT1 at 0,0`() {
        val addr = VramAddress()
        addr.fineYScroll = 0
        addr.horizontalNameTable = true
        addr.verticalNameTable = false
        addr.coarseYScroll = 0
        addr.coarseXScroll = 0

        val relative = addr.asAddress()
        assertThat(relative, equalTo(0x0400))
    }

    @Test
    fun `vram address with coarse Y and X offsets`() {
        val addr = VramAddress()
        addr.fineYScroll = 0
        addr.horizontalNameTable = false
        addr.verticalNameTable = false
        addr.coarseYScroll = 5
        addr.coarseXScroll = 10

        val relative = addr.asAddress()
        assertThat(relative, equalTo(0x00A0 + 0x000A))
    }

    @Test
    fun `vram address properly transitions between nametables horizontally`() {
        val addr = VramAddress()
        addr.fineYScroll = 0
        addr.coarseYScroll = 0

        addr.horizontalNameTable = false
        addr.verticalNameTable = false
        addr.coarseXScroll = 31
        assertThat(addr.asAddress(), equalTo(0x001F))

        addr.incrementHorizontalPosition()
        assertThat(addr.horizontalNameTable, equalTo(true))
        assertThat(addr.coarseXScroll, equalTo(0))
        assertThat(addr.asAddress(), equalTo(0x0400))
    }

    @Test
    fun `vram address setUpper7Bits and setLowerByte properly distribute bits`() {
        val addr = VramAddress()
        
        addr.setUpper7Bits(0x7F.toByte())
        
        assertThat(addr.fineYScroll, equalTo(3))
        assertThat(addr.getNameTableNum(), equalTo(3))
        assertThat(addr.coarseYScroll, equalTo(0x18))
        
        addr.setLowerByte(0xFF.toByte())
        
        assertThat(addr.coarseXScroll, equalTo(31))
        assertThat(addr.coarseYScroll, equalTo(31))
    }

    @Test
    fun `first $2006 write clears fine Y bit 2`() {
        val addr = VramAddress()
        addr.fineYScroll = 7

        addr.setUpper7Bits(0x00)

        assertThat(addr.fineYScroll, equalTo(0))
    }
}
