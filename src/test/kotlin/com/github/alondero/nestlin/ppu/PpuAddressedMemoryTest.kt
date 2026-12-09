package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.toSignedByte
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PpuAddressedMemoryTest {

    val addressedMemory: PpuAddressedMemory

    init {
        addressedMemory = PpuAddressedMemory()
    }


    @Test
    fun baseNametableAddress() {
        addressedMemory[0] = 0b00000010
        assertThat(addressedMemory.controller.baseNametableAddr(), equalTo(0x2800))
    }

    @Test
    fun vramAddressIncrement() {
        addressedMemory[0] = 0b00000100
        assertThat(addressedMemory.controller.vramAddressIncrement(), equalTo(32))
    }

    @Test
    fun spritePatternTableAddress() {
        addressedMemory[0] = 0b00001000
        assertThat(addressedMemory.controller.spritePatternTableAddress(), equalTo(0x1000))
    }

    @Test
    fun backgroundPatternTableAddress() {
        addressedMemory[0] = 0b00010000
        assertThat(addressedMemory.controller.backgroundPatternTableAddress(), equalTo(0x1000))
    }

    @Test
    fun spriteSize() {
        addressedMemory[0] = 0b00100000
        assertThat(addressedMemory.controller.spriteSize(), equalTo(Control.SpriteSize.X_8_16))
    }

    @Test
    fun setControlCorrectlySetsNametableAddress() {
        addressedMemory[0] = 0b00101010

        assertThat(addressedMemory.tempVRamAddress.verticalNameTable, equalTo(true))
        assertThat(addressedMemory.tempVRamAddress.horizontalNameTable, equalTo(false))
    }

    @Test
    fun setScrollCorrectlySetsCoarseAndFineYScrollWhenToggleOn() {
        setToggleOn()
        addressedMemory[5] = 0xF3.toSignedByte()

        assertThat(addressedMemory.tempVRamAddress.coarseYScroll, equalTo(0x1E))
        assertThat(addressedMemory.tempVRamAddress.fineYScroll, equalTo(3))
    }

    @Test
    fun setScrollCorrectlySetsCoarseXScrollWhenToggleOff() {
        addressedMemory[5] = 0xFF.toSignedByte()

        assertThat(addressedMemory.tempVRamAddress.coarseXScroll, equalTo(0x1F))
        assertThat(addressedMemory.fineXScroll, equalTo(0b111))
    }

    @Test
    fun setUpper7BitsOn2006CallWhenToggleOff() {
        addressedMemory[6] = 0xFF.toSignedByte()

        with(addressedMemory.tempVRamAddress) {
            assertThat(fineYScroll, equalTo(3))
            assertThat(verticalNameTable, equalTo(true))
            assertThat(horizontalNameTable, equalTo(true))
            assertThat(coarseYScroll, equalTo(0x18))
        }
    }

    @Test
    fun `setUpper7Bits clears fine Y high bit`() {
        addressedMemory.tempVRamAddress.fineYScroll = 0b100

        addressedMemory[6] = 0b00110000.toSignedByte()

        assertThat(addressedMemory.tempVRamAddress.fineYScroll, equalTo(0b011))
    }

    @Test
    fun setLowerByteOn2006CallWhenToggleOn() {
        setToggleOn()
        addressedMemory[6] = 0xFF.toSignedByte()

        with(addressedMemory.tempVRamAddress) {
            assertThat(coarseXScroll, equalTo(0x1F))
            assertThat(coarseYScroll, equalTo(0x07))
        }
    }

    private fun setToggleOn() {
        addressedMemory[5] = 0
    }
}
