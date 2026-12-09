package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.ui.FrameListener
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PpuForcedBlankBackdropTest {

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
    fun `rendering disabled scans out backdrop color for visible pixels`() {
        val memory = Memory()
        val ppu = Ppu(memory)

        val backdropIndex = 0x21
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F00] = backdropIndex.toByte()

        memory.ppuAddressedMemory.mask.register = 0

        val frame = runOneFrame(ppu)

        val expected = NesPalette.getRgb(backdropIndex)
        for (y in intArrayOf(0, 60, 110, 120, 200, 239)) {
            for (x in intArrayOf(0, 50, 128, 200, 255)) {
                assertThat("pixel ($x,$y)", frame.scanlines[y][x], equalTo(expected))
            }
        }
    }
}
