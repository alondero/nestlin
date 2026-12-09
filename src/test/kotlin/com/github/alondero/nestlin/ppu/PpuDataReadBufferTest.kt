package com.github.alondero.nestlin.ppu

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PpuDataReadBufferTest {

    private fun setVramAddress(ppu: PpuAddressedMemory, addr: Int) {
        ppu[6] = ((addr shr 8) and 0x3F).toByte()
        ppu[6] = (addr and 0xFF).toByte()
    }

    @Test
    fun `palette read fills the buffer with the nametable byte underneath`() {
        val ppu = PpuAddressedMemory()
        ppu.ppuInternalMemory[0x2F00] = 0xAB.toByte()
        ppu.ppuInternalMemory[0x3F00] = 0x21.toByte()

        setVramAddress(ppu, 0x3F00)
        val paletteValue = ppu[7]
        assertThat("palette returned immediately", paletteValue, equalTo(0x21.toByte()))

        setVramAddress(ppu, 0x2000)
        val buffered = ppu[7]
        assertThat("buffer held nametable-under-palette", buffered, equalTo(0xAB.toByte()))
    }

    @Test
    fun `palette write masks stored value to six bits`() {
        val ppu = PpuAddressedMemory()
        setVramAddress(ppu, 0x3F00)
        ppu[7] = 0xFF.toByte()

        setVramAddress(ppu, 0x3F00)
        assertThat("\$FF write masked to \$3F on read", ppu[7], equalTo(0x3F.toByte()))
    }

    @Test
    fun `palette read takes high two bits from open bus`() {
        listOf(0x00, 0x40, 0x80, 0xC0).forEach { openBusSeed ->
            val ppu = PpuAddressedMemory()
            setVramAddress(ppu, 0x3F00)
            ppu[7] = 0x21.toByte()
            setVramAddress(ppu, 0x3F00)
            ppu[1] = openBusSeed.toByte()
            assertThat(
                "PPUMASK bit 0 = 0 (greyscale off) was not assumed",
                ppu.mask.greyscale(),
                equalTo(false),
            )
            val expected = (0x21 or openBusSeed).toByte()
            assertThat(
                "open bus $openBusSeed merged into bits 7-6",
                ppu[7],
                equalTo(expected),
            )
        }
    }

    @Test
    fun `palette read applies greyscale mask when enabled`() {
        val ppu = PpuAddressedMemory()
        setVramAddress(ppu, 0x3F00)
        ppu[7] = 0x21.toByte()
        setVramAddress(ppu, 0x3F00)
        ppu[1] = 0x81.toByte()
        assertThat(ppu.mask.greyscale(), equalTo(true))

        assertThat("grayscale forces low nibble to 0", ppu[7], equalTo(0xA0.toByte()))
    }

    @Test
    fun `palette read latches combined byte on open bus`() {
        val ppu = PpuAddressedMemory()
        setVramAddress(ppu, 0x3F00)
        ppu[7] = 0x21.toByte()
        setVramAddress(ppu, 0x3F00)
        ppu[1] = 0x80.toByte()

        val read = ppu[7]
        assertThat("palette read returns merged value", read, equalTo(0xA1.toByte()))

        val status = ppu[2]
        assertThat(
            "open bus now holds the palette-read result",
            status.toInt() and 0x1F,
            equalTo(0x01),
        )
    }

    @Test
    fun `palette read still fills shadow buffer from nametable under it`() {
        val ppu = PpuAddressedMemory()
        ppu.ppuInternalMemory[0x2F05] = 0xCD.toByte()
        ppu.ppuInternalMemory[0x3F05] = 0x21.toByte()

        setVramAddress(ppu, 0x3F05)
        ppu[1] = 0x80.toByte()
        assertThat(ppu[7], equalTo(0xA1.toByte()))

        setVramAddress(ppu, 0x2000)
        assertThat("shadow buffer preserved \$2F05 nametable byte", ppu[7], equalTo(0xCD.toByte()))
    }
}
