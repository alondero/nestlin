package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.ui.FrameListener
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PpuBackgroundScrollAlignmentTest {

    private val backdropIndex = 0x0F
    private val litIndex = 0x16

    private fun runOneFrame(ppu: Ppu): Frame {
        var captured: Frame? = null
        ppu.addFrameListener(object : FrameListener {
            override fun frameUpdated(frame: Frame) {
                captured = frame
            }
        })
        var guard = 400_000
        while (captured == null && guard-- > 0) ppu.tick()
        return captured ?: error("PPU did not complete a frame")
    }

    private fun setUpColumnPattern(): Ppu {
        val memory = Memory()
        val ppu = Ppu(memory)
        val mem = memory.ppuAddressedMemory.ppuInternalMemory

        val chr = ByteArray(0x2000)
        for (row in 0..7) chr[1 * 16 + row] = 0xFF.toByte()
        for (row in 0..7) chr[3 * 16 + row] = 0xFF.toByte()
        mem.loadChrRom(chr)

        for (row in 0 until 30) {
            val base = 0x2000 + row * 32
            mem[base + 0] = 1
            mem[base + 1] = 2
            for (col in 2 until 32) mem[base + col] = 3
        }

        mem[0x3F00] = backdropIndex.toByte()
        mem[0x3F01] = litIndex.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0000_1010.toByte()
        return ppu
    }

    @Test
    fun `scroll 0 leftmost tile columns are not shifted`() {
        val ppu = setUpColumnPattern()
        val frame = runOneFrame(ppu)

        val lit = NesPalette.getRgb(litIndex)
        val dark = NesPalette.getRgb(backdropIndex)
        val y = 100

        assertThat("px 0 (col0) must be lit at scroll 0", frame.scanlines[y][0], equalTo(lit))
        assertThat("px 4 (col0) must be lit at scroll 0", frame.scanlines[y][4], equalTo(lit))
        assertThat("px 8 (col1) must be dark at scroll 0", frame.scanlines[y][8], equalTo(dark))
        assertThat("px 12 (col1) must be dark at scroll 0", frame.scanlines[y][12], equalTo(dark))
        assertThat("px 16 (col2) must be lit at scroll 0", frame.scanlines[y][16], equalTo(lit))
        assertThat("px 20 (col2) must be lit at scroll 0", frame.scanlines[y][20], equalTo(lit))
    }

    @Test
    fun `scroll 0 rightmost columns still render from the first nametable`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        val mem = memory.ppuAddressedMemory.ppuInternalMemory
        mem.mirroring = PpuInternalMemory.Mirroring.VERTICAL

        val chr = ByteArray(0x2000)
        for (row in 0..7) chr[1 * 16 + row] = 0xFF.toByte()
        mem.loadChrRom(chr)

        for (row in 0 until 30) {
            val base = 0x2000 + row * 32
            for (col in 0 until 32) mem[base + col] = 0
            mem[base + 30] = 1
            mem[base + 31] = 1
        }
        for (addr in 0x2400 until 0x2400 + 960) mem[addr] = 0

        mem[0x3F00] = backdropIndex.toByte()
        mem[0x3F01] = litIndex.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0000_1010.toByte()

        val frame = runOneFrame(ppu)
        val lit = NesPalette.getRgb(litIndex)
        val dark = NesPalette.getRgb(backdropIndex)
        val y = 100
        val row = frame.scanlines[y]
        val litXs = (0..255).filter { row[it] == lit }
        val diag = "litXs=${litXs.take(5)}..${litXs.takeLast(5)} count=${litXs.size}"

        assertThat("px 239 (col29) dark ($diag)", row[239], equalTo(dark))
        assertThat("px 240 (col30) lit ($diag)", row[240], equalTo(lit))
        assertThat("px 248 (col31) lit ($diag)", row[248], equalTo(lit))
        assertThat("px 255 (col31) lit ($diag)", row[255], equalTo(lit))
    }
}
