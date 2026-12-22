package com.github.alondero.nestlin.apu

internal class SampleClock(private val step: Double) {
    private val inverse = 1.0 / step
    private val halfStep = (0.5 + step) - 0.5
    private val quarterStep = (0.25 + step) - 0.25
    private val eighthStep = (0.125 + step) - 0.125

    var phase = 0.0
        private set

    fun advance(from: Double, limit: Int): Int {
        var accumulator = from
        var cycles = 0
        do {
            if (accumulator >= 0.125) {
                val ceiling: Double
                val rounded: Double
                when {
                    accumulator >= 0.5 -> {
                        ceiling = 1.0
                        rounded = halfStep
                    }
                    accumulator >= 0.25 -> {
                        ceiling = 0.5
                        rounded = quarterStep
                    }
                    else -> {
                        ceiling = 0.25
                        rounded = eighthStep
                    }
                }
                var skip = minOf(((ceiling - accumulator) * inverse).toInt(), limit - cycles)
                if (accumulator + skip * rounded >= ceiling) skip--
                if (skip > 0) {
                    accumulator += skip * rounded
                    cycles += skip
                    if (cycles == limit) break
                }
            }
            accumulator += step
            cycles++
        } while (cycles < limit && accumulator < 1.0)
        phase = accumulator
        return cycles
    }
}
