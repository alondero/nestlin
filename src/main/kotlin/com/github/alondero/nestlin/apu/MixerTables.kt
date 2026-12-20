package com.github.alondero.nestlin.apu

internal object MixerTables {
    private val pulseTable = DoubleArray(31) { pulseFormula(it) }
    private val tndTable = DoubleArray(16 * 16 * 128) { index ->
        tndFormula(
            triangle = index ushr 11,
            noise = (index ushr 7) and 15,
            dmc = index and 127,
        )
    }

    fun pulse(sum: Int): Double =
        if (sum in 0..30) pulseTable[sum] else pulseFormula(sum)

    fun tnd(triangle: Int, noise: Int, dmc: Int): Double =
        if (triangle in 0..15 && noise in 0..15 && dmc in 0..127) {
            tndTable[(triangle shl 11) or (noise shl 7) or dmc]
        } else {
            tndFormula(triangle, noise, dmc)
        }

    private fun pulseFormula(sum: Int): Double =
        if (sum > 0) 95.88 / ((8128.0 / sum) + 100.0) else 0.0

    private fun tndFormula(triangle: Int, noise: Int, dmc: Int): Double {
        if (triangle > 0 || noise > 0 || dmc > 0) {
            val sum = (triangle / 8227.0) + (noise / 12241.0) + (dmc / 22638.0)
            if (sum > 0.0) return 159.79 / ((1.0 / sum) + 100.0)
        }
        return 0.0
    }
}
