package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.greaterThan
import org.junit.jupiter.api.Test

class PpuAimBrightnessTest {

    private fun tickToVblank(ppu: Ppu) {
        var guard = 400_000
        while (ppu.currentScanline < POST_RENDER_SCANLINE && guard-- > 0) ppu.tick()
        check(ppu.currentScanline >= POST_RENDER_SCANLINE) { "PPU never reached vblank" }
    }

    @Test
    fun `beamHasDrawnRow is true only once the beam has moved strictly past the row`() {
        assertThat(beamHasDrawnRow(targetY = 100, beamScanline = 50), equalTo(false))
        assertThat(beamHasDrawnRow(targetY = 100, beamScanline = 100), equalTo(false))
        assertThat(beamHasDrawnRow(targetY = 100, beamScanline = 101), equalTo(true))
        assertThat(beamHasDrawnRow(targetY = 239, beamScanline = 241), equalTo(true))
    }

    @Test
    fun `aimBrightness reads the live frame's bright backdrop after it is drawn`() {
        val memory = Memory()
        val ppu = Ppu(memory)

        // Force-blank the whole frame to a BRIGHT backdrop (white, index 0x30). With
        // rendering disabled the PPU scans out the backdrop for every visible pixel.
        memory.ppuAddressedMemory.ppuInternalMemory[0x3F00] = 0x30.toByte()
        memory.ppuAddressedMemory.mask.register = 0

        tickToVblank(ppu)   // beam past every visible row, frame drawn

        // On-screen pixels report the bright backdrop (R+G+B well over the 384 cutoff).
        assertThat(ppu.aimBrightness(128, 120), greaterThan(384))
        assertThat(ppu.aimBrightness(0, 0), greaterThan(384))
        assertThat(ppu.aimBrightness(255, 239), greaterThan(384))
    }

    @Test
    fun `aimBrightness returns -1 for off-screen coordinates`() {
        val ppu = Ppu(Memory())
        assertThat(ppu.aimBrightness(-1, 0), equalTo(-1))
        assertThat(ppu.aimBrightness(0, -1), equalTo(-1))
        assertThat(ppu.aimBrightness(RESOLUTION_WIDTH, 0), equalTo(-1))
        assertThat(ppu.aimBrightness(0, RESOLUTION_HEIGHT), equalTo(-1))
    }

    @Test
    fun `aimBrightness reports dark for a row the beam has not reached yet`() {
        // Fresh PPU: beam is at scanline 0, so a lower row has not been drawn this
        // frame. The gate must return 0 rather than the frame's (stale) contents.
        val ppu = Ppu(Memory())
        assertThat(ppu.aimBrightness(128, 200), equalTo(0))
    }
}
