package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PpuSpriteOverflowTest {

    private fun tickToScanline(ppu: Ppu, target: Int) {
        var guard = 400_000
        while (ppu.currentScanline < target && guard-- > 0) ppu.tick()
    }

    private fun tickUntilOverflow(ppu: Ppu, memory: Memory) {
        var guard = 400_000
        while (!memory.ppuAddressedMemory.status.spriteOverflow() && guard-- > 0) ppu.tick()
        if (!memory.ppuAddressedMemory.status.spriteOverflow()) error("sprite overflow flag was never set")
    }

    @Test
    fun `ninth sprite on a scanline sets the overflow flag`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.mask.register = 0b0000_1000.toByte()

        tickToScanline(ppu, 100)

        assertThat(memory.ppuAddressedMemory.status.spriteOverflow(), equalTo(true))
    }

    @Test
    fun `eight or fewer sprites never set the overflow flag`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        for (i in 8 until 64) oam[i * 4] = 0xF0.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0000_1000.toByte()

        tickToScanline(ppu, 100)

        assertThat(memory.ppuAddressedMemory.status.spriteOverflow(), equalTo(false))
    }

    @Test
    fun `8x16 sprites use their full height for overflow evaluation`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        for (i in 9 until 64) oam[i * 4] = 0xF0.toByte()
        memory.ppuAddressedMemory.controller.register = 0b0010_0000.toByte()

        tickToScanline(ppu, 8)
        memory.ppuAddressedMemory.mask.register = 0b0000_1000.toByte()
        while (ppu.currentScanline == 8 && ppu.currentCycle <= 64) ppu.tick()

        assertThat(memory.ppuAddressedMemory.status.spriteOverflow(), equalTo(true))
    }

    @Test
    fun `reading PPUSTATUS returns and preserves the overflow flag`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        for (i in 9 until 64) oam[i * 4] = 0xF0.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0000_1000.toByte()

        tickUntilOverflow(ppu, memory)
        val statusRead = memory[0x2002].toInt() and 0xFF

        assertThat(statusRead and 0x20, equalTo(0x20))
        assertThat(memory.ppuAddressedMemory.status.spriteOverflow(), equalTo(true))
    }

    @Test
    fun `overflow remains latched when later scanlines have no ninth sprite`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        for (i in 9 until 64) oam[i * 4] = 0xF0.toByte()
        memory.ppuAddressedMemory.mask.register = 0b0000_1000.toByte()

        tickUntilOverflow(ppu, memory)
        for (i in 0 until 9) oam[i * 4] = 0xF0.toByte()
        tickToScanline(ppu, 100)

        assertThat(memory.ppuAddressedMemory.status.spriteOverflow(), equalTo(true))
    }

    @Test
    fun `overflow flag is cleared at the pre-render line`() {
        val memory = Memory()
        val ppu = Ppu(memory)
        memory.ppuAddressedMemory.mask.register = 0b0000_1000.toByte()

        tickToScanline(ppu, 100)
        assertThat(memory.ppuAddressedMemory.status.spriteOverflow(), equalTo(true))

        var guard = 400_000
        do {
            ppu.tick()
            if (guard-- <= 0) error("never reached start of next frame")
        } while (!(ppu.currentScanline == 0 && ppu.currentCycle in 1..40))
        assertThat(memory.ppuAddressedMemory.status.spriteOverflow(), equalTo(false))
    }
}
