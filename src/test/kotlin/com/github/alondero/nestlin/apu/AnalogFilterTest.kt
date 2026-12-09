package com.github.alondero.nestlin.apu

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.closeTo
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.greaterThan
import com.natpryce.hamkrest.lessThan
import com.natpryce.hamkrest.lessThanOrEqualTo
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AnalogFilterTest {

    private val sampleRate = 44100.0

    private val settlingSamples = (sampleRate * 0.005).toInt()

    private fun render(inputFn: (Int) -> Double, nSamples: Int): DoubleArray {
        val filter = AnalogFilter(sampleRate)
        val out = DoubleArray(nSamples)
        for (i in 0 until nSamples) {
            out[i] = filter.process(inputFn(i))
        }
        return out
    }

    private fun rms(samples: DoubleArray, from: Int, to: Int): Double {
        var sumSq = 0.0
        for (i in from until to) sumSq += samples[i] * samples[i]
        return kotlin.math.sqrt(sumSq / (to - from))
    }

    @Test
    fun `90 Hz high pass drains DC to near zero`() {
        val samples = render({ 1.0 }, 1024)
        val last = samples[samples.size - 1]
        assertThat(
            "DC input should be drained to near zero by the 90 Hz HP (got $last)",
            abs(last), lessThan(0.05)
        )
    }

    @Test
    fun `cascaded HPs strongly attenuate a 60 Hz tone`() {
        val samples = render({ i -> sin(2.0 * PI * 60.0 * i / sampleRate) }, 4096)
        val inRms = 1.0 / kotlin.math.sqrt(2.0)
        val outRms = rms(samples, settlingSamples, samples.size)
        val hp90  = 1.0 / kotlin.math.sqrt(1.0 + (90.0 / 60.0).let { it * it })
        val hp440 = 1.0 / kotlin.math.sqrt(1.0 + (440.0 / 60.0).let { it * it })
        val expectedAttenuation = hp90 * hp440
        val ratio = outRms / inRms
        assertThat(
            "60 Hz should be reduced to ~$expectedAttenuation× of input RMS by the cascaded HPs (got $ratio)",
            ratio, closeTo(expectedAttenuation, 0.015)
        )
    }

    @Test
    fun `100 Hz tone is attenuated by both high-pass stages`() {
        val samples = render({ i -> sin(2.0 * PI * 100.0 * i / sampleRate) }, 4096)
        val outRms = rms(samples, settlingSamples, samples.size)
        val inRms = 1.0 / kotlin.math.sqrt(2.0)
        val hp90  = 1.0 / kotlin.math.sqrt(1.0 + (90.0 / 100.0).let { it * it })
        val hp440 = 1.0 / kotlin.math.sqrt(1.0 + (440.0 / 100.0).let { it * it })
        val expected = hp90 * hp440
        val ratio = outRms / inRms
        assertThat(
            "100 Hz should be reduced to ~$expected× of input RMS (got $ratio)",
            ratio, closeTo(expected, 0.02)
        )
    }

    @Test
    fun `1 kHz tone passes through the filter chain with minimal attenuation`() {
        val samples = render({ i -> sin(2.0 * PI * 1000.0 * i / sampleRate) }, 4096)
        val inRms = 1.0 / kotlin.math.sqrt(2.0)
        val outRms = rms(samples, settlingSamples, samples.size)
        val ratio = outRms / inRms
        assertThat(
            "1 kHz should pass through the filter chain (got ${"%.3f".format(ratio)})",
            ratio, greaterThan(0.85)
        )
        assertThat(ratio, lessThanOrEqualTo(1.0))
    }

    @Test
    fun `14 kHz low pass attenuates a 15 kHz tone`() {
        val samples = render({ i -> sin(2.0 * PI * 15000.0 * i / sampleRate) }, 8192)
        val inRms = 1.0 / kotlin.math.sqrt(2.0)
        val outRms = rms(samples, settlingSamples, samples.size)
        val ratio = outRms / inRms
        assertThat(
            "15 kHz should be attenuated by the 14 kHz LP (got ${"%.3f".format(ratio)})",
            ratio, lessThan(0.85)
        )
    }

    @Test
    fun `silence passes through unchanged`() {
        val filter = AnalogFilter(sampleRate)
        repeat(1024) {
            assertThat(filter.process(0.0), equalTo(0.0))
        }
    }

    @Test
    fun `reset clears filter state`() {
        val filter = AnalogFilter(sampleRate)
        repeat(1024) { filter.process(1.0) }
        filter.reset()
        assertThat(filter.process(0.0), equalTo(0.0))
    }

    @Test
    fun `sustained tone output is stable across calls`() {
        val samples = render({ i -> sin(2.0 * PI * 1000.0 * i / sampleRate) }, 8192)
        val mid = rms(samples, 2048, 4096)
        val end = rms(samples, 6144, 8192)
        val drift = abs(mid - end) / mid
        assertThat(
            "1 kHz tone RMS should not drift (mid=$mid, end=$end, drift=$drift)",
            drift, lessThan(0.05)
        )
    }
}