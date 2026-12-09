package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.ui.FrameListener
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PpuMaskLayerGatingTest {

    private val backdropIndex = 0x21
    private val bgColorIndex = 0x16
    private val spriteColorIndex = 0x2A

    private fun solidChr(): ByteArray {
        val chr = ByteArray(0x2000)
        for (tile in 0..1) {
            for (row in 0..7) {
                chr[tile * 16 + row] = 0xFF.toByte()
                chr[tile * 16 + 8 + row] = 0xFF.toByte()
            }
        }
        return chr
    }

    private fun setUpPpu(): Pair<Memory, Ppu> {
        val memory = Memory()
        val ppu = Ppu(memory)
        val mem = memory.ppuAddressedMemory.ppuInternalMemory
        mem.loadChrRom(solidChr())
        for (i in 0 until 960) mem[0x2000 + i] = 0
        mem[0x3F00] = backdropIndex.toByte()
        mem[0x3F03] = bgColorIndex.toByte()
        mem[0x3F13] = spriteColorIndex.toByte()
        return memory to ppu
    }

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
    fun `sprites-only mode does not render background tiles`() {
        val (memory, ppu) = setUpPpu()
        memory.ppuAddressedMemory.mask.register = 0b0001_0100.toByte()

        val frame = runOneFrame(ppu)

        assertThat("pixel (128,120)", frame.scanlines[120][128], equalTo(NesPalette.getRgb(backdropIndex)))
    }

    @Test
    fun `background renders the rightmost pixel column`() {
        val (memory, ppu) = setUpPpu()
        memory.ppuAddressedMemory.mask.register = 0b0000_1010.toByte()

        val frame = runOneFrame(ppu)

        val expected = NesPalette.getRgb(bgColorIndex)
        for (y in intArrayOf(0, 60, 120, 200, 239)) {
            assertThat("pixel (255,$y)", frame.scanlines[y][255], equalTo(expected))
        }
    }

    @Test
    fun `background-only mode does not render sprites`() {
        val (memory, ppu) = setUpPpu()
        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        oam[0] = 49.toByte()
        oam[1] = 0
        oam[2] = 0
        oam[3] = 100.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0000_1010.toByte()

        val frame = runOneFrame(ppu)

        assertThat("pixel (103,53)", frame.scanlines[53][103], equalTo(NesPalette.getRgb(bgColorIndex)))
    }
}
