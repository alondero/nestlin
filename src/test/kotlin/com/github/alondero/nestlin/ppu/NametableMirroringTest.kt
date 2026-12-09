package com.github.alondero.nestlin.ppu

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class NametableMirroringTest {

    @Test
    fun `horizontal mirroring - 0x2000 and 0x2400 write to same location in nameTable0`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.HORIZONTAL

        memory[0x2000] = 0x42

        memory[0x2400] = 0x99.toByte()

        assertThat(memory[0x2000], equalTo(0x99.toByte()))
        assertThat(memory[0x2400], equalTo(0x99.toByte()))
    }

    @Test
    fun `horizontal mirroring - 0x2800 and 0x2C00 write to same location in nameTable1`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.HORIZONTAL

        memory[0x2800] = 0x55

        memory[0x2C00] = 0xAA.toByte()

        assertThat(memory[0x2800], equalTo(0xAA.toByte()))
        assertThat(memory[0x2C00], equalTo(0xAA.toByte()))
    }

    @Test
    fun `horizontal mirroring - different offsets within mirrored regions work correctly`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.HORIZONTAL

        memory[0x2010] = 0x11.toByte()
        memory[0x2410] = 0x22.toByte()

        memory[0x2820] = 0x33.toByte()
        memory[0x2C20] = 0x44.toByte()

        assertThat(memory[0x2010], equalTo(0x22.toByte()))
        assertThat(memory[0x2410], equalTo(0x22.toByte()))
        assertThat(memory[0x2820], equalTo(0x44.toByte()))
        assertThat(memory[0x2C20], equalTo(0x44.toByte()))
    }

    @Test
    fun `horizontal mirroring - NT0 and NT1 are independent`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.HORIZONTAL

        memory[0x2000] = 0x10.toByte()
        memory[0x2800] = 0x20.toByte()

        assertThat(memory[0x2000], equalTo(0x10.toByte()))
        assertThat(memory[0x2400], equalTo(0x10.toByte()))
        assertThat(memory[0x2800], equalTo(0x20.toByte()))
        assertThat(memory[0x2C00], equalTo(0x20.toByte()))
    }

    @Test
    fun `vertical mirroring - 0x2000 and 0x2800 write to same location in nameTable0`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.VERTICAL

        memory[0x2000] = 0x42.toByte()
        memory[0x2800] = 0x99.toByte()

        assertThat(memory[0x2000], equalTo(0x99.toByte()))
        assertThat(memory[0x2800], equalTo(0x99.toByte()))
    }

    @Test
    fun `vertical mirroring - 0x2400 and 0x2C00 write to same location in nameTable1`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.VERTICAL

        memory[0x2400] = 0x55.toByte()
        memory[0x2C00] = 0xAA.toByte()

        assertThat(memory[0x2400], equalTo(0xAA.toByte()))
        assertThat(memory[0x2C00], equalTo(0xAA.toByte()))
    }

    @Test
    fun `vertical mirroring - NT0 and NT1 are independent`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.VERTICAL

        memory[0x2000] = 0x10.toByte()
        memory[0x2400] = 0x20.toByte()

        assertThat(memory[0x2000], equalTo(0x10.toByte()))
        assertThat(memory[0x2800], equalTo(0x10.toByte()))
        assertThat(memory[0x2400], equalTo(0x20.toByte()))
        assertThat(memory[0x2C00], equalTo(0x20.toByte()))
    }

    @Test
    fun `0x3000-0x3EFF mirror range reads and writes CIRAM addresses in every mode`() {
        for (mirroring in PpuInternalMemory.Mirroring.entries) {
            val memory = PpuInternalMemory().apply { this.mirroring = mirroring }

            for (address in 0x3000..0x3EFF) {
                val mirroredAddress = address - 0x1000
                val value = address.toByte()
                memory[address] = value
                assertThat(memory[mirroredAddress], equalTo(value))
                assertThat(memory[address], equalTo(value))

                val lowerWrite = (value.toInt() xor 0xFF).toByte()
                memory[mirroredAddress] = lowerWrite
                assertThat(memory[address], equalTo(lowerWrite))
            }
        }
    }

    @Test
    fun `one-screen mirroring maps all four windows to the selected table`() {
        val windows = listOf(0x2000, 0x2400, 0x2800, 0x2C00)
        val cases = listOf(
            Triple(PpuInternalMemory.Mirroring.ONE_SCREEN_LOWER,
                PpuInternalMemory.Mirroring.ONE_SCREEN_UPPER, 0x31.toByte()),
            Triple(PpuInternalMemory.Mirroring.ONE_SCREEN_UPPER,
                PpuInternalMemory.Mirroring.ONE_SCREEN_LOWER, 0x72.toByte())
        )

        for ((mirroring, otherMode, marker) in cases) {
            val memory = PpuInternalMemory().apply { this.mirroring = mirroring }
            memory[0x2017] = marker

            for (window in windows) {
                assertThat(memory[window + 0x17], equalTo(marker))
            }

            val otherMarker = (marker.toInt() xor 0xFF).toByte()
            memory.mirroring = otherMode
            assertThat(memory[0x2017], equalTo(0.toByte()))
            memory[0x2C17] = otherMarker
            for (window in windows) {
                assertThat(memory[window + 0x17], equalTo(otherMarker))
            }

            memory.mirroring = mirroring
            for (window in windows) {
                assertThat(memory[window + 0x17], equalTo(marker))
            }
        }
    }

    @Test
    fun `four-screen mirroring - all four nametables are independent`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.FOUR_SCREEN

        memory[0x2000] = 0x11.toByte()
        memory[0x2400] = 0x22.toByte()
        memory[0x2800] = 0x33.toByte()
        memory[0x2C00] = 0x44.toByte()

        assertThat(memory[0x2000], equalTo(0x11.toByte()))
        assertThat(memory[0x2400], equalTo(0x22.toByte()))
        assertThat(memory[0x2800], equalTo(0x33.toByte()))
        assertThat(memory[0x2C00], equalTo(0x44.toByte()))
    }

    @Test
    fun `four-screen mirroring - 0x2000 and 0x2400 do NOT alias (unlike horizontal)`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.FOUR_SCREEN

        memory[0x2000] = 0x42.toByte()
        memory[0x2400] = 0x99.toByte()

        assertThat(memory[0x2000], equalTo(0x42.toByte()))
        assertThat(memory[0x2400], equalTo(0x99.toByte()))
    }

    @Test
    fun `four-screen mirroring - 0x2000 and 0x2800 do NOT alias (unlike vertical)`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.FOUR_SCREEN

        memory[0x2000] = 0x42.toByte()
        memory[0x2800] = 0x99.toByte()

        assertThat(memory[0x2000], equalTo(0x42.toByte()))
        assertThat(memory[0x2800], equalTo(0x99.toByte()))
    }

    @Test
    fun `four-screen mirroring - offsets within a table are addressed correctly`() {
        val memory = PpuInternalMemory()
        memory.mirroring = PpuInternalMemory.Mirroring.FOUR_SCREEN

        memory[0x23FF] = 0x1F.toByte()
        memory[0x27FF] = 0x2F.toByte()
        memory[0x2BFF] = 0x3F.toByte()
        memory[0x2FFF] = 0x4F.toByte()

        assertThat(memory[0x23FF], equalTo(0x1F.toByte()))
        assertThat(memory[0x27FF], equalTo(0x2F.toByte()))
        assertThat(memory[0x2BFF], equalTo(0x3F.toByte()))
        assertThat(memory[0x2FFF], equalTo(0x4F.toByte()))
    }

    @Test
    fun `four-screen state round-trips all four nametables`() {
        val original = PpuInternalMemory()
        original.mirroring = PpuInternalMemory.Mirroring.FOUR_SCREEN
        original[0x2000] = 0xA1.toByte()
        original[0x2400] = 0xB2.toByte()
        original[0x2800] = 0xC3.toByte()
        original[0x2C00] = 0xD4.toByte()

        val bytes = ByteArrayOutputStream().also { original.saveState(DataOutputStream(it)) }.toByteArray()

        val restored = PpuInternalMemory()
        restored.loadState(DataInputStream(ByteArrayInputStream(bytes)))

        assertThat(restored.mirroring, equalTo(PpuInternalMemory.Mirroring.FOUR_SCREEN))
        assertThat(restored[0x2000], equalTo(0xA1.toByte()))
        assertThat(restored[0x2400], equalTo(0xB2.toByte()))
        assertThat(restored[0x2800], equalTo(0xC3.toByte()))
        assertThat(restored[0x2C00], equalTo(0xD4.toByte()))
    }

    @Test
    fun `non-four-screen state does not carry the extra nametables`() {
        val horizontal = PpuInternalMemory().apply { mirroring = PpuInternalMemory.Mirroring.HORIZONTAL }
        val fourScreen = PpuInternalMemory().apply { mirroring = PpuInternalMemory.Mirroring.FOUR_SCREEN }

        val hBytes = ByteArrayOutputStream().also { horizontal.saveState(DataOutputStream(it)) }.toByteArray()
        val fBytes = ByteArrayOutputStream().also { fourScreen.saveState(DataOutputStream(it)) }.toByteArray()

        assertThat(fBytes.size - hBytes.size, equalTo(0x800))
    }
}
