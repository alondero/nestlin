package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.Apu
import com.github.alondero.nestlin.Memory
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.greaterThan
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

class ExpansionAudioChannelTest {

    private val ntscCpuHz = 1_789_773.0

    private val sampleRateHz = 44_100.0

    @Test
    fun `register and clear track the expansion channel list`() {
        val (_, apu) = Memory.createWithApu()
        val ch1 = NullExpansionChannel()
        val ch2 = NullExpansionChannel()

        assertThat(apu.expansionChannelCount(), equalTo(0))
        apu.registerExpansionChannel(ch1)
        assertThat(apu.expansionChannelCount(), equalTo(1))
        apu.registerExpansionChannel(ch2)
        assertThat(apu.expansionChannelCount(), equalTo(2))

        apu.registerExpansionChannel(ch1)
        assertThat(apu.expansionChannelCount(), equalTo(2))

        apu.clearExpansionChannels()
        assertThat(apu.expansionChannelCount(), equalTo(0))
    }

    @Test
    fun `silent expansion channel does not change mixer output`() {
        val withChannel = renderToSamples(0.05) { apu ->
            apu.registerExpansionChannel(NullExpansionChannel())
        }
        val withoutChannel = renderToSamples(0.05) {  }

        assertThat(withChannel.size, equalTo(withoutChannel.size))
        val firstDiff = withChannel.indices.firstOrNull { withChannel[it] != withoutChannel[it] }
        assertThat(firstDiff, equalTo<Int?>(null))
    }

    @Test
    fun `1 kHz square expansion channel produces a 1 kHz peak in the mixer output`() {
        val samples = renderToSamples(0.25) { apu ->
            apu.registerExpansionChannel(FakeSquareChannel(frequencyHz = 1000.0, cpuHz = ntscCpuHz))
        }

        assertThat(samples.size, greaterThan(8000))

        val mag1000 = goertzelMagnitude(samples, 1000.0, sampleRateHz)
        val mag500  = goertzelMagnitude(samples,  500.0, sampleRateHz)
        val mag1500 = goertzelMagnitude(samples, 1500.0, sampleRateHz)
        val mag2000 = goertzelMagnitude(samples, 2000.0, sampleRateHz)

        assertThat(
            "1 kHz magnitude $mag1000 should dominate 500 Hz magnitude $mag500",
            mag1000 > mag500 * 5.0,
            equalTo(true)
        )
        assertThat(
            "1 kHz magnitude $mag1000 should dominate 1500 Hz magnitude $mag1500",
            mag1000 > mag1500 * 5.0,
            equalTo(true)
        )
        assertThat(
            "1 kHz magnitude $mag1000 should dominate 2000 Hz magnitude $mag2000",
            mag1000 > mag2000 * 5.0,
            equalTo(true)
        )
        assertThat(
            "1 kHz magnitude $mag1000 should be measurably above noise (got $mag1000)",
            mag1000 > 100.0,
            equalTo(true)
        )
    }

    @Test
    fun `clearing the expansion channel silences subsequent output`() {
        val (_, apu) = Memory.createWithApu()
        val ch = FakeSquareChannel(frequencyHz = 1000.0, cpuHz = ntscCpuHz)
        apu.registerExpansionChannel(ch)
        runCycles(apu, seconds = 0.05)
        apu.getAudioSamples()
        apu.clearExpansionChannels()
        runCycles(apu, seconds = 0.2)
        val postClear = apu.getAudioSamples()
        val mag = goertzelMagnitude(postClear, 1000.0, sampleRateHz)
        assertThat("After clear, 1 kHz magnitude should collapse (got $mag)",
            mag < 50.0, equalTo(true))
    }


    private fun renderToSamples(seconds: Double, configure: (Apu) -> Unit): ShortArray {
        val (_, apu) = Memory.createWithApu()
        configure(apu)
        runCycles(apu, seconds)
        return apu.getAudioSamples()
    }

    private fun runCycles(apu: Apu, seconds: Double) {
        val cycles = (ntscCpuHz * seconds).toInt()
        repeat(cycles) { apu.tick() }
    }

    private fun goertzelMagnitude(samples: ShortArray, freqHz: Double, sampleRateHz: Double): Double {
        if (samples.isEmpty()) return 0.0
        val k = (samples.size * freqHz / sampleRateHz).toInt().coerceAtLeast(1)
        val w = 2.0 * PI * k / samples.size
        val coeff = 2.0 * cos(w)
        var s1 = 0.0
        var s2 = 0.0
        for (i in samples.indices) {
            val s = samples[i].toDouble() + coeff * s1 - s2
            s2 = s1
            s1 = s
        }
        val powerSq = s1 * s1 + s2 * s2 - coeff * s1 * s2
        return if (powerSq > 0) sqrt(powerSq) else 0.0
    }
}

private class NullExpansionChannel : ExpansionAudioChannel {
    override fun tick(cycles: Int) {  }
    override fun currentSample(): Float = 0.0f
}

private class FakeSquareChannel(frequencyHz: Double, cpuHz: Double) : ExpansionAudioChannel {
    private val halfPeriodCycles = (cpuHz / (2.0 * frequencyHz)).toInt().coerceAtLeast(1)
    private var counter = 0
    private var high = false

    override fun tick(cycles: Int) {
        counter += cycles
        while (counter >= halfPeriodCycles) {
            counter -= halfPeriodCycles
            high = !high
        }
    }

    override fun currentSample(): Float = if (high) 1.0f else 0.0f
}
