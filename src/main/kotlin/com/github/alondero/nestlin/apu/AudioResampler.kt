package com.github.alondero.nestlin.apu

import kotlin.math.roundToInt

class AudioResampler(
    inputRate: Double,
    outputRate: Double,
    bufferCapacity: Int = 16384
) {
    private val ratio = inputRate / outputRate
    private val buffer = ShortArray(bufferCapacity)
    private var head = 0
    private var tail = 0
    private var size = 0
    private var position = 0.0

    fun push(samples: ShortArray, count: Int = samples.size) {
        require(count in 0..samples.size)
        for (i in 0 until count) {
            val sample = samples[i]
            if (size < buffer.size) {
                buffer[tail] = sample
                tail = if (tail + 1 == buffer.size) 0 else tail + 1
                size++
            } else {
                buffer[tail] = sample
                tail = if (tail + 1 == buffer.size) 0 else tail + 1
                head = if (head + 1 == buffer.size) 0 else head + 1
                position -= 1.0
            }
        }
    }

    fun resample(output: ShortArray, maxSamples: Int): Int {
        if (maxSamples <= 0) return 0

        var produced = 0
        while (produced < maxSamples) {
            val idx = position.toInt()
            if (idx + 1 >= size) break

            val s0 = sampleAt(idx).toInt()
            val s1 = sampleAt(idx + 1).toInt()
            val frac = position - idx
            val mixed = s0 + ((s1 - s0) * frac)
            output[produced] = mixed.roundToInt().coerceIn(-32768, 32767).toShort()
            produced++
            position += ratio
        }

        if (position < 0) {
            head = 0
            position = 0.0
        } else {
            val toDiscard = position.toInt()
            if (toDiscard > 0) {
                discard(toDiscard)
                position -= toDiscard
            }
        }

        return produced
    }

    fun clear() {
        head = 0
        tail = 0
        size = 0
        position = 0.0
    }

    private fun sampleAt(offset: Int): Short {
        val index = ((head + offset) % buffer.size + buffer.size) % buffer.size
        return buffer[index]
    }

    private fun discard(count: Int) {
        val toDrop = minOf(count, size)
        if (toDrop <= 0) return
        head = ((head + toDrop) % buffer.size + buffer.size) % buffer.size
        size -= toDrop
    }
}
