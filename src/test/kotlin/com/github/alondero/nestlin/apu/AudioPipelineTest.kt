package com.github.alondero.nestlin.apu

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.greaterThan
import com.natpryce.hamkrest.lessThan
import com.natpryce.hamkrest.greaterThanOrEqualTo
import org.junit.jupiter.api.Test
import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.Apu

class AudioPipelineTest {

    @Test
    fun bufferFillsOverTimeWithoutThrottling() {
        val (_, apu) = Memory.createWithApu()

        val totalCycles = 29830 * 60
        var cycles = 0
        while (cycles < totalCycles) {
            apu.tick()
            cycles++
        }

        val available = apu.getAudioSamples().size
        assertThat(available, greaterThan(0))
    }

    @Test
    fun bufferLevelRemainsStableOverManyFrames() {
        val (_, apu) = Memory.createWithApu()

        val bufferLevels = mutableListOf<Int>()

        val totalCycles = 29830 * 300
        var cycles = 0
        var frameCount = 0
        while (cycles < totalCycles) {
            apu.tick()
            cycles++

            if (cycles % 29830 == 0) {
                frameCount++
                val samples = apu.getAudioSamples()
                bufferLevels.add(samples.size)
            }
        }

        val firstHalfAverage = bufferLevels.take(bufferLevels.size / 2).average()
        val secondHalfAverage = bufferLevels.drop(bufferLevels.size / 2).average()

        assertThat(secondHalfAverage, greaterThan(firstHalfAverage * 0.5))
    }

    @Test
    fun mixingFormulaProducesConsistentOutputRange() {
        val (memory, apu) = Memory.createWithApu()

        memory[0x4000] = 0x50.toByte()
        memory[0x4001] = 0x00.toByte()
        memory[0x4002] = 0x00.toByte()
        memory[0x4003] = 0x01.toByte()
        memory[0x4015] = 0x01.toByte()

        val totalCycles = 29830 * 10
        var cycles = 0
        while (cycles < totalCycles) {
            apu.tick()
            cycles++
        }

        val samples = apu.getAudioSamples()

        for (sample in samples) {
            val value = sample.toInt()
            assertThat(value, greaterThan(-32768))
            assertThat(value, lessThan(32767))
        }

        assertThat(samples.size, greaterThan(0))
    }

    @Test
    fun `write to 4000 through Memory actually configures the APU pulse channel`() {
        val (memory, apu) = Memory.createWithApu()

        memory[0x4015] = 0x01.toByte()
        memory[0x4000] = 0xFF.toByte()
        memory[0x4001] = 0x00.toByte()
        memory[0x4002] = 0x08.toByte()
        memory[0x4003] = 0x08.toByte()

        repeat(2) { apu.tick() }

        val output = apu.pulse1Output()
        assertThat(
            "Memory.write($4000-$4003) must configure pulse1 via the factory wiring; " +
                "pulse1.output() was $output — wiring regression (issue #22)",
            output,
            greaterThan(0)
        )
    }

    @Test
    fun emptyBufferDoesNotCauseCrash() {
        val (_, apu) = Memory.createWithApu()

        val initialSamples = apu.getAudioSamples()
        assertThat(initialSamples.size, equalTo(0))

        repeat(100) { apu.tick() }
        val afterMinimalTicks = apu.getAudioSamples()

        assertThat(afterMinimalTicks.size, greaterThanOrEqualTo(0))
    }

    @Test
    fun frameCounterResetDoesNotCorruptCycleAccumulator() {
        val (_, apu) = Memory.createWithApu()

        val samplesPerFrame = mutableListOf<Int>()

        repeat(5) { frame ->
            var cycles = 0
            while (cycles < 29830) {
                apu.tick()
                cycles++
            }
            val samples = apu.getAudioSamples()
            samplesPerFrame.add(samples.size)
        }

        val avg = samplesPerFrame.average()
        for (count in samplesPerFrame) {
            assertThat(count.toDouble(), greaterThan(avg * 0.9))
            assertThat(count.toDouble(), lessThan(avg * 1.1))
        }
    }
}
