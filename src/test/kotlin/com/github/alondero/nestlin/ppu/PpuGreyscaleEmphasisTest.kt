package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.ui.FrameListener
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PpuGreyscaleEmphasisTest {

    private val backdropIndex = 0x21

    private fun runOneFrame(ppu: Ppu): Frame {
        var captured: Frame? = null
        ppu.addFrameListener(object : FrameListener {
            override fun frameUpdated(frame: Frame) { captured = frame }
        })
        var guard = 400_000
        while (captured == null && guard-- > 0) ppu.tick()
        return captured ?: error("PPU did not complete a frame")
    }

    @Test
    fun `greyscale bit masks the palette index to the grey column`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F00] = backdropIndex.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0000_0001.toByte()

        val frame = runOneFrame(ppu)

        assertThat(frame.scanlines[120][128], equalTo(NesPalette.getRgb(0x20)))
    }

    @Test
    fun `red emphasis attenuates green and blue channels`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F00] = backdropIndex.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0010_0000.toByte()

        val frame = runOneFrame(ppu)
        val pixel = frame.scanlines[120][128]
        val base = NesPalette.getRgb(backdropIndex)

        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val baseR = (base shr 16) and 0xFF
        val baseG = (base shr 8) and 0xFF
        val baseB = base and 0xFF

        assertThat("red channel unchanged", r, equalTo(baseR))
        assertThat("green attenuated", g < baseG, equalTo(true))
        assertThat("blue attenuated", b < baseB, equalTo(true))
    }

    @Test
    fun `no greyscale or emphasis leaves the palette colour untouched`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F00] = backdropIndex.toByte()
        memory.ppuAddressedMemory.mask.register = 0

        val frame = runOneFrame(ppu)

        assertThat(frame.scanlines[120][128], equalTo(NesPalette.getRgb(backdropIndex)))
    }

    @Test
    fun `green emphasis attenuates red and blue channels`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F00] = backdropIndex.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0100_0000.toByte()

        val frame = runOneFrame(ppu)
        val pixel = frame.scanlines[120][128]
        val base = NesPalette.getRgb(backdropIndex)

        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val baseR = (base shr 16) and 0xFF
        val baseG = (base shr 8) and 0xFF
        val baseB = base and 0xFF

        assertThat("red attenuated", r < baseR, equalTo(true))
        assertThat("green channel unchanged", g, equalTo(baseG))
        assertThat("blue attenuated", b < baseB, equalTo(true))
    }

    @Test
    fun `blue emphasis attenuates red and green channels`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F00] = backdropIndex.toByte()
        memory.ppuAddressedMemory.mask.register = 0b1000_0000.toByte()

        val frame = runOneFrame(ppu)
        val pixel = frame.scanlines[120][128]
        val base = NesPalette.getRgb(backdropIndex)

        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val baseR = (base shr 16) and 0xFF
        val baseG = (base shr 8) and 0xFF
        val baseB = base and 0xFF

        assertThat("red attenuated", r < baseR, equalTo(true))
        assertThat("green attenuated", g < baseG, equalTo(true))
        assertThat("blue channel unchanged", b, equalTo(baseB))
    }

    @Test
    fun `all-three emphasis bits attenuate every channel`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F00] = backdropIndex.toByte()
        memory.ppuAddressedMemory.mask.register = 0b1110_0000.toByte()

        val frame = runOneFrame(ppu)
        val pixel = frame.scanlines[120][128]
        val base = NesPalette.getRgb(backdropIndex)

        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val baseR = (base shr 16) and 0xFF
        val baseG = (base shr 8) and 0xFF
        val baseB = base and 0xFF

        assertThat("red attenuated", r < baseR, equalTo(true))
        assertThat("green attenuated", g < baseG, equalTo(true))
        assertThat("blue attenuated", b < baseB, equalTo(true))
    }
}
