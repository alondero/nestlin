package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.setBit
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.greaterThanOrEqualTo
import com.natpryce.hamkrest.lessThanOrEqualTo
import org.junit.jupiter.api.Test

class A12EdgeRateTest {

    @Test
    fun `one A12 rising edge per rendered scanline`() {
        val memory = Memory()
        val ppu = Ppu(memory)

        memory.ppuAddressedMemory.ppuInternalMemory.chrReadDelegate = PpuInternalMemory.ChrRead { _ -> 0 }

        var risingEdgeCount = 0
        memory.ppuAddressedMemory.ppuInternalMemory.a12EdgeListener = { rising ->
            if (rising) risingEdgeCount++
        }
        memory.ppuAddressedMemory.ppuInternalMemory.resetA12State()

        memory.ppuAddressedMemory.controller.register = 0x08.toByte()
        memory.ppuAddressedMemory.mask.register = 0x18.toByte()

        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        for (i in 0 until 64) {
            oam[i * 4] = (i * 3).toByte()
            oam[i * 4 + 1] = (i and 0xFF).toByte()
            oam[i * 4 + 2] = 0
            oam[i * 4 + 3] = (i * 4).toByte()
        }

        for (i in 0 until 89342) {
            ppu.tick()
        }

        println("A12EdgeRateTest: rising edges per frame = $risingEdgeCount")

        assertThat(
            "A12 rising edges per frame should be ~241 (was $risingEdgeCount)",
            risingEdgeCount,
            lessThanOrEqualTo(245)
        )
        assertThat(
            "A12 rising edges per frame should be ~241 (was $risingEdgeCount)",
            risingEdgeCount,
            greaterThanOrEqualTo(235)
        )
    }
}
