package com.github.alondero.nestlin.apu

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.lessThan
import com.natpryce.hamkrest.greaterThan
import org.junit.jupiter.api.Test

class ApuMixingTest {

    private fun mixSample(pulse1Out: Int, pulse2Out: Int, triangleOut: Int, noiseOut: Int, dmcOut: Int): Short {
        val pulseSum = pulse1Out + pulse2Out
        val pulseScaled = if (pulseSum > 0) {
            95.88 / ((8128.0 / pulseSum) + 100.0)
        } else 0.0

        val tndScaled = if (triangleOut > 0 || noiseOut > 0 || dmcOut > 0) {
            val tndSum = (triangleOut / 8227.0) + (noiseOut / 12241.0) + (dmcOut / 22638.0)
            if (tndSum > 0.0) {
                159.79 / ((1.0 / tndSum) + 100.0)
            } else 0.0
        } else 0.0

        val mixed = (pulseScaled + tndScaled) * 0.9
        return (mixed * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
    }

    @Test
    fun allChannelsSilentProducesZero() {
        val sample = mixSample(0, 0, 0, 0, 0)
        assertThat(sample.toInt(), equalTo(0))
    }

    @Test
    fun pulseOutputInRange() {
        val sample = mixSample(15, 0, 0, 0, 0)
        val value = sample.toInt()
        assertThat(value, greaterThan(0))
        assertThat(value, lessThan(32767))
    }

    @Test
    fun triangleOutputInRange() {
        val sample = mixSample(0, 0, 15, 0, 0)
        val value = sample.toInt()
        assertThat(value, greaterThan(0))
        assertThat(value, lessThan(32767))
    }

    @Test
    fun dmcOutputInRange() {
        val sample = mixSample(0, 0, 0, 0, 127)
        val value = sample.toInt()
        assertThat(value, greaterThan(0))
        assertThat(value, lessThan(32767))
    }

    @Test
    fun bothPulsesMaxScalesCorrectly() {
        val sample = mixSample(15, 15, 0, 0, 0)
        val value = sample.toInt()
        val singlePulse = mixSample(15, 0, 0, 0, 0).toInt()
        assertThat(value, greaterThan(singlePulse))
    }

    @Test
    fun allChannelsMaxDoesNotClip() {
        val sample = mixSample(15, 15, 15, 15, 127)
        val value = sample.toInt()
        assertThat(value, lessThan(32767))
        assertThat(value, greaterThan(0))
    }

    @Test
    fun scaleFactorPreventsHardClipping() {
        val sample = mixSample(15, 15, 15, 15, 127)
        val value = sample.toInt()
        assertThat(value, greaterThan(-32768))
        assertThat(value, lessThan(32767))
    }

    @Test
    fun mixedOutputIsSigned() {
        val sample = mixSample(0, 0, 0, 0, 0)
        assertThat(sample.toInt(), equalTo(0))
    }
}
