package com.github.alondero.nestlin.testutil

import kotlin.math.roundToInt

internal class OriginalAudioResampler(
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

    fun push(samples: ShortArray) {
        for (sample in samples) {
            if (size < buffer.size) {
                buffer[tail] = sample
                tail = ((tail + 1) % buffer.size + buffer.size) % buffer.size
                size++
            } else {
                buffer[tail] = sample
                tail = ((tail + 1) % buffer.size + buffer.size) % buffer.size
                head = ((head + 1) % buffer.size + buffer.size) % buffer.size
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
