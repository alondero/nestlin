package com.github.alondero.nestlin.apu

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MixerTablesTest {
    @Test
    fun `every valid pulse and TND entry matches the original expression bit for bit`() {
        for (sum in 0..30) {
            assertEquals(originalPulse(sum).toRawBits(), MixerTables.pulse(sum).toRawBits(), "pulse=$sum")
        }
        for (triangle in 0..15) for (noise in 0..15) for (dmc in 0..127) {
            assertEquals(originalTnd(triangle, noise, dmc).toRawBits(), MixerTables.tnd(triangle, noise, dmc).toRawBits(),
                "triangle=$triangle noise=$noise dmc=$dmc")
        }
    }

    @Test
    fun `out of range pulse sums fall back to the original expression`() {
        for (sum in intArrayOf(-1, 31, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertEquals(originalPulse(sum).toRawBits(), MixerTables.pulse(sum).toRawBits(), "pulse=$sum")
        }
    }

    @Test
    fun `out of range TND components fall back without aliasing neighboring tuples`() {
        val cases = listOf(
            Triple(-1, 0, 0), Triple(16, 0, 0), Triple(Int.MIN_VALUE, 0, 0), Triple(Int.MAX_VALUE, 0, 0),
            Triple(0, -1, 0), Triple(0, 16, 0), Triple(0, Int.MIN_VALUE, 0), Triple(0, Int.MAX_VALUE, 0),
            Triple(0, 0, -1), Triple(0, 0, 128), Triple(0, 0, Int.MIN_VALUE), Triple(0, 0, Int.MAX_VALUE),
            Triple(-1, 16, 128), Triple(Int.MIN_VALUE, Int.MAX_VALUE, -1),
        )
        for ((triangle, noise, dmc) in cases) {
            assertEquals(originalTnd(triangle, noise, dmc).toRawBits(), MixerTables.tnd(triangle, noise, dmc).toRawBits(),
                "triangle=$triangle noise=$noise dmc=$dmc")
        }
    }

    private fun originalPulse(sum: Int): Double =
        if (sum > 0) 95.88 / ((8128.0 / sum) + 100.0) else 0.0

    private fun originalTnd(triangle: Int, noise: Int, dmc: Int): Double {
        if (triangle > 0 || noise > 0 || dmc > 0) {
            val sum = (triangle / 8227.0) + (noise / 12241.0) + (dmc / 22638.0)
            if (sum > 0.0) return 159.79 / ((1.0 / sum) + 100.0)
        }
        return 0.0
    }
}
