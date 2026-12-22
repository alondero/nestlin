package com.github.alondero.nestlin

import com.github.alondero.nestlin.apu.*
import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.setBit
import java.io.DataInput
import java.io.DataOutput

class Apu(private val dmaPort: DmaPort) {
    private val apuMemory = ApuAddressedMemory()
    private val frameCounter = FrameCounter()

    private val SAMPLE_RATE = 44100.0
    private val audioBuffer = AudioBuffer(sampleRate = SAMPLE_RATE.toInt(), bufferSize = 8192)

    private val analogFilter = AnalogFilter(SAMPLE_RATE)

    val pulse1 = PulseChannel(channelId = 1)
    val pulse2 = PulseChannel(channelId = 2)
    val triangle = TriangleChannel()
    val noise = NoiseChannel()
    val dmc = DmcChannel(dmaPort)

    private val expansionChannels = mutableListOf<ExpansionAudioChannel>()

    private var cycleAccumulator = 0.0
    private var cpuCycleCounter = 0
    private var frameIrq = false

    @Volatile
    var outputMuted: Boolean = false

    private val EXPANSION_GAIN = 0.15

    private var sampleClock = SampleClock(SAMPLE_RATE / Region.NTSC.cpuFrequencyHz)
    private val queuedSamples = ShortArray(256)
    private var queuedSampleCount = 0

    var region: Region = Region.NTSC
        set(value) {
            field = value
            frameCounter.region = value
            noise.region = value
            dmc.region = value
            sampleClock = SampleClock(SAMPLE_RATE / cpuFreq)
        }

    private val cpuFreq: Double get() = region.cpuFrequencyHz

    fun outputSampleRateHz(): Double = SAMPLE_RATE
    fun cpuCycles(): Int = cpuCycleCounter
    fun frameCounterStep(): Int = frameCounter.step
    fun frameCounterMaxCycles(): Int = frameCounter.maxCycles()
    fun audioBufferAvailableSamples(): Int = audioBuffer.availableSamples()
    fun audioBufferCapacity(): Int = audioBuffer.capacity
    fun cycleAccumulatorValue(): Double = cycleAccumulator

    fun pulse1Output(): Int = pulse1.output()
    fun pulse2Output(): Int = pulse2.output()
    fun triangleOutput(): Int = triangle.output()
    fun noiseOutput(): Int = noise.output()
    fun dmcOutput(): Int = dmc.output()

    fun tick() {
        cpuCycleCounter++

        val frameResult = frameCounter.tick()

        if (frameResult.quarterFrame) clockQuarterFrame()

        if (frameResult.halfFrame) clockHalfFrame()

        if (frameResult.resetClock) {
            clockQuarterFrame()
            clockHalfFrame()
        }

        if (frameResult.irq) {
            frameIrq = true
        }

        if (cpuCycleCounter % 2 == 0) {
            pulse1.clockTimer()
            pulse2.clockTimer()
            noise.clockTimer()
        }
        triangle.clockTimer()
        dmc.clockTimer()

        if (expansionChannels.isNotEmpty()) {
            for (i in expansionChannels.indices) expansionChannels[i].tick(1)
        }

        cycleAccumulator += SAMPLE_RATE / cpuFreq
        if (cycleAccumulator >= 1.0) {
            cycleAccumulator -= 1.0
            mixAndBuffer()
        }

        if (cpuCycleCounter >= frameCounter.maxCycles()) {
            cpuCycleCounter = 0
        }
    }

    internal fun cyclesUntilDmcFetch(): Int = dmc.cyclesUntilFetch()

    internal fun cyclesUntilFrameIrq(): Int = if (frameIrq) Int.MAX_VALUE else frameCounter.cyclesUntilIrq()

    internal fun advance(cycles: Int) {
        var remaining = cycles
        if (expansionChannels.isNotEmpty()) {
            while (remaining-- > 0) tick()
            return
        }
        while (remaining > 0) {
            val quiet = minOf(
                frameCounter.cyclesUntilEvent(),
                frameCounter.maxCycles() - cpuCycleCounter,
                dmc.cyclesUntilFetch(),
            ) - 1
            if (quiet <= 0) {
                flushSamples()
                tick()
                remaining--
            } else {
                val span = minOf(quiet, remaining)
                advanceQuietly(span)
                remaining -= span
            }
        }
        flushSamples()
    }

    private fun advanceQuietly(cycles: Int) {
        frameCounter.skipQuietCycles(cycles)
        var remaining = cycles
        while (remaining > 0) {
            val span = sampleClock.advance(cycleAccumulator, remaining)
            val accumulator = sampleClock.phase
            val halfRateClocks = ((cpuCycleCounter + span) shr 1) - (cpuCycleCounter shr 1)
            cpuCycleCounter += span
            pulse1.clockTimer(halfRateClocks)
            pulse2.clockTimer(halfRateClocks)
            noise.clockTimer(halfRateClocks)
            triangle.clockTimer(span)
            dmc.clockTimerWithoutFetch(span)
            if (accumulator >= 1.0) {
                cycleAccumulator = accumulator - 1.0
                queueSample(mixSample())
            } else {
                cycleAccumulator = accumulator
            }
            remaining -= span
        }
    }

    private fun queueSample(sample: Short) {
        if (outputMuted) return
        queuedSamples[queuedSampleCount++] = sample
        if (queuedSampleCount == queuedSamples.size) flushSamples()
    }

    private fun flushSamples() {
        if (queuedSampleCount == 0) return
        audioBuffer.write(queuedSamples, queuedSampleCount)
        queuedSampleCount = 0
    }

    private fun mixAndBuffer() {
        val sample = mixSample()
        if (!outputMuted) audioBuffer.write(sample)
    }

    private fun mixSample(): Short {
        val pulse1Out = pulse1.output()
        val pulse2Out = pulse2.output()
        val triangleOut = triangle.output()
        val noiseOut = noise.output()
        val dmcOut = dmc.output()

        val pulseSum = pulse1Out + pulse2Out

        val pulseScaled = MixerTables.pulse(pulseSum)
        val tndScaled = MixerTables.tnd(triangleOut, noiseOut, dmcOut)

        var mixed = (pulseScaled + tndScaled) * 0.9

        if (expansionChannels.isNotEmpty()) {
            var expSum = 0.0
            for (i in expansionChannels.indices) expSum += expansionChannels[i].currentSample()
            mixed += expSum * EXPANSION_GAIN
        }

        val filtered = analogFilter.process(mixed)
        return (filtered * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
    }

    fun getAudioSamples(output: ShortArray): Int = audioBuffer.read(output)

    fun getAudioSamples(): ShortArray {
        val available = audioBuffer.availableSamples()
        if (available == 0) {
            return EMPTY_AUDIO
        }

        val output = ShortArray(available)
        audioBuffer.read(output, available)
        return output
    }

    private companion object {
        val EMPTY_AUDIO = ShortArray(0)
    }

    fun handleRegisterWrite(address: Int, value: Byte) {
        apuMemory[address] = value

        when (address) {
            0x00 -> pulse1.write4000(value)
            0x01 -> pulse1.write4001(value)
            0x02 -> pulse1.write4002(value)
            0x03 -> pulse1.write4003(value)
            0x04 -> pulse2.write4000(value)
            0x05 -> pulse2.write4001(value)
            0x06 -> pulse2.write4002(value)
            0x07 -> pulse2.write4003(value)
            0x08 -> triangle.write4008(value)
            0x0A -> triangle.write400A(value)
            0x0B -> triangle.write400B(value)
            0x0C -> noise.write400C(value)
            0x0E -> noise.write400E(value)
            0x0F -> noise.write400F(value)
            0x10 -> dmc.write4010(value)
            0x11 -> dmc.write4011(value)
            0x12 -> dmc.write4012(value)
            0x13 -> dmc.write4013(value)
            0x15 -> handleStatusWrite(value)
            0x17 -> {
                frameCounter.write4017(value, cpuCycleCounter)
                if (value.isBitSet(6)) {
                    frameIrq = false
                }
            }
        }
    }

    fun handleRegisterRead(address: Int): Byte {
        return when (address) {
            0x15 -> handleStatusRead()
            else -> apuMemory[address]
        }
    }

    fun peekRegisterRead(address: Int): Byte = when (address) {
        0x15 -> peekStatusRead()
        else -> apuMemory[address]
    }

    private fun peekStatusRead(): Byte {
        var status: Byte = 0
        if (pulse1.getLengthCounterValue() > 0) status = status.setBit(0)
        if (pulse2.getLengthCounterValue() > 0) status = status.setBit(1)
        if (triangle.getLengthCounterValue() > 0) status = status.setBit(2)
        if (noise.getLengthCounterValue() > 0) status = status.setBit(3)
        if (dmc.getBytesRemaining() > 0) status = status.setBit(4)
        if (frameIrq) status = status.setBit(6)
        if (dmc.irqPending) status = status.setBit(7)
        return status
    }

    private fun handleStatusWrite(value: Byte) {
        apuMemory.status = value

        dmc.clearIrq()

        if (!value.isBitSet(0)) {
            pulse1.disableChannel()
        } else {
            pulse1.isEnabled = true
        }

        if (!value.isBitSet(1)) {
            pulse2.disableChannel()
        } else {
            pulse2.isEnabled = true
        }

        if (!value.isBitSet(2)) {
            triangle.disableChannel()
        } else {
            triangle.isEnabled = true
        }

        if (!value.isBitSet(3)) {
            noise.disableChannel()
        } else {
            noise.isEnabled = true
        }

        dmc.setChannelEnabled(value.isBitSet(4))
    }

    private fun handleStatusRead(): Byte {
        var status: Byte = 0

        if (pulse1.getLengthCounterValue() > 0) status = status.setBit(0)
        if (pulse2.getLengthCounterValue() > 0) status = status.setBit(1)
        if (triangle.getLengthCounterValue() > 0) status = status.setBit(2)
        if (noise.getLengthCounterValue() > 0) status = status.setBit(3)
        if (dmc.getBytesRemaining() > 0) status = status.setBit(4)

        if (frameIrq) status = status.setBit(6)
        if (dmc.irqPending) status = status.setBit(7)

        frameIrq = false

        return status
    }

    fun isIrqPending(): Boolean = frameIrq || dmc.irqPending

    fun registerExpansionChannel(channel: ExpansionAudioChannel) {
        if (!expansionChannels.contains(channel)) {
            expansionChannels.add(channel)
        }
    }

    fun clearExpansionChannels() {
        expansionChannels.clear()
    }

    fun expansionChannelCount(): Int = expansionChannels.size

    private fun clockQuarterFrame() {
        pulse1.clockEnvelope()
        pulse2.clockEnvelope()
        triangle.clockLinearCounter()
        noise.clockEnvelope()
    }

    private fun clockHalfFrame() {
        pulse1.clockLengthAndSweep()
        pulse2.clockLengthAndSweep()
        triangle.clockLength()
        noise.clockLength()
    }

    fun saveState(out: DataOutput, version: Int = SaveState.VERSION) {
        out.writeDouble(cycleAccumulator)
        out.writeInt(cpuCycleCounter)
        out.writeBoolean(frameIrq)
        apuMemory.saveState(out)
        frameCounter.saveState(out, version)
        pulse1.saveState(out)
        pulse2.saveState(out)
        triangle.saveState(out)
        noise.saveState(out)
        dmc.saveState(out)
    }

    fun loadState(input: DataInput, version: Int = SaveState.VERSION) {
        cycleAccumulator = input.readDouble()
        cpuCycleCounter = input.readInt()
        frameIrq = input.readBoolean()
        apuMemory.loadState(input)
        frameCounter.loadState(input, version)
        pulse1.loadState(input)
        pulse2.loadState(input)
        triangle.loadState(input)
        noise.loadState(input)
        dmc.loadState(input)
    }
}
