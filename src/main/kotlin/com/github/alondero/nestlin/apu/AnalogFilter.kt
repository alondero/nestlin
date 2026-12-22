package com.github.alondero.nestlin.apu

import kotlin.math.PI
import kotlin.math.abs

class AnalogFilter(private val sampleRate: Double) {

    private val cHp90 = sampleRate / (PI * 90.0)
    private val cHp440 = sampleRate / (PI * 440.0)
    private val cLp14k = sampleRate / (PI * 14000.0)

    private val lpA0 = 1.0 / (1.0 + cLp14k)
    private val lpA1 = (cLp14k - 1.0) / (1.0 + cLp14k)
    private val hp90A0 = cHp90 / (1.0 + cHp90)
    private val hp90A1 = (cHp90 - 1.0) / (1.0 + cHp90)
    private val hp440A0 = cHp440 / (1.0 + cHp440)
    private val hp440A1 = (cHp440 - 1.0) / (1.0 + cHp440)

    private var hp90PrevOut = 0.0
    private var hp90PrevIn = 0.0
    private var hp440PrevOut = 0.0
    private var hp440PrevIn = 0.0
    private var lp14kPrevOut = 0.0
    private var lp14kPrevIn = 0.0

    fun process(input: Double): Double {
        val hp90 = hp90A0 * (input - hp90PrevIn) + hp90A1 * hp90PrevOut
        hp90PrevIn = input
        hp90PrevOut = flushTiny(hp90)

        val hp440 = hp440A0 * (hp90 - hp440PrevIn) + hp440A1 * hp440PrevOut
        hp440PrevIn = hp90PrevOut
        hp440PrevOut = flushTiny(hp440)

        val lp14k = lpA0 * (hp440 + lp14kPrevIn) + lpA1 * lp14kPrevOut
        lp14kPrevIn = hp440PrevOut
        lp14kPrevOut = flushTiny(lp14k)

        return lp14k
    }

    private fun flushTiny(value: Double): Double = if (abs(value) < NEGLIGIBLE) 0.0 else value

    private companion object {
        const val NEGLIGIBLE = 1e-200
    }

    fun reset() {
        hp90PrevOut = 0.0
        hp90PrevIn = 0.0
        hp440PrevOut = 0.0
        hp440PrevIn = 0.0
        lp14kPrevOut = 0.0
        lp14kPrevIn = 0.0
    }
}