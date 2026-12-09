package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class PaletteRamMaskTest {

    @Test
    fun `direct palette write masks to six bits`() {
        val palette = PaletteRam()
        palette[0] = 0xFF.toByte()
        assertThat("\$FF masked to \$3F", palette[0].toUnsignedInt(), equalTo(0x3F))
    }

    @Test
    fun `every palette write alias masks to six bits`() {
        val palette = PaletteRam()
        for (index in 0..0x1F) {
            palette[index] = 0xC3.toByte()
        }
        for (index in 0..0x1F) {
            val stored = palette[index].toUnsignedInt()
            assertThat(
                "palette[$index] should be masked to \$3F",
                stored,
                equalTo(stored and 0x3F),
            )
        }
    }

    @Test
    fun `mirrored write masks but still aliases to underlying entry`() {
        val palette = PaletteRam()
        palette[0x10] = 0xC0.toByte()
        assertThat(
            "backdrop mirror (\$3F10) -> \$3F00 holds masked write",
            palette[0x00].toUnsignedInt(),
            equalTo(0x00),
        )
        assertThat(
            "read via mirror sees same masked value",
            palette[0x10].toUnsignedInt(),
            equalTo(0x00),
        )
    }

    @Test
    fun `un-masked high bits never appear in storage`() {
        val palette = PaletteRam()
        val samples = listOf(0x40, 0x80, 0xC0, 0x7F, 0xFF, 0xBD)
        for (sample in samples) {
            palette[0x01] = sample.toByte()
            assertThat(
                "write $sample stored as ${sample and 0x3F}",
                palette[0x01].toUnsignedInt(),
                equalTo(sample and 0x3F),
            )
        }
    }
}
