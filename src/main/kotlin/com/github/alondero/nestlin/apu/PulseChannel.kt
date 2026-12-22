package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class PulseChannel(val channelId: Int) {
    private val envelope = Envelope()
    private val lengthCounter = LengthCounter()
    private val sweep = Sweep(channelId)

    var isEnabled: Boolean = false
    var dutyCycle: Int = 0
    var timerPeriod: Int = 0
    var timerCounter: Int = 0
    var sequenceStep: Int = 0

    private val dutySequences = arrayOf(
        intArrayOf(0, 1, 0, 0, 0, 0, 0, 0),
        intArrayOf(0, 1, 1, 0, 0, 0, 0, 0),
        intArrayOf(0, 1, 1, 1, 1, 0, 0, 0),
        intArrayOf(1, 0, 0, 1, 1, 1, 1, 1)
    )

    fun write4000(value: Byte) {
        dutyCycle = (value.toUnsignedInt() shr 6) and 0x03
        val loopHaltFlag = value.isBitSet(5)
        lengthCounter.halt = loopHaltFlag
        envelope.loop = loopHaltFlag
        envelope.constantVolume = value.isBitSet(4)
        envelope.volume = value.toUnsignedInt() and 0x0F
    }

    fun write4001(value: Byte) {
        val sweepEnabled = value.isBitSet(7)
        val sweepPeriod = (value.toUnsignedInt() shr 4) and 0x07
        val sweepNegate = value.isBitSet(3)
        val sweepShift = value.toUnsignedInt() and 0x07

        sweep.configure(sweepEnabled, sweepPeriod, sweepNegate, sweepShift)
        sweep.reloadFlag = true
    }

    fun write4002(value: Byte) {
        timerPeriod = (timerPeriod and 0x700) or value.toUnsignedInt()
    }

    fun write4003(value: Byte) {
        val lengthLoad = (value.toUnsignedInt() shr 3) and 0x1F
        timerPeriod = (timerPeriod and 0x0FF) or ((value.toUnsignedInt() and 0x07) shl 8)

        if (isEnabled) {
            lengthCounter.loadCounter(lengthLoad)
        }

        sequenceStep = 0
        timerCounter = timerPeriod
        envelope.startFlag = true
    }

    fun clockTimer() {
        if (timerCounter > 0) {
            timerCounter--
        } else {
            timerCounter = timerPeriod
            sequenceStep = (sequenceStep + 1) and 0x07
        }
    }

    internal fun clockTimer(clocks: Int) {
        if (timerCounter >= clocks) {
            timerCounter -= clocks
            return
        }
        val remaining = clocks - timerCounter - 1
        if (remaining <= timerPeriod) {
            timerCounter = timerPeriod - remaining
            sequenceStep = (sequenceStep + 1) and 0x07
        } else {
            val length = timerPeriod + 1
            timerCounter = timerPeriod - remaining % length
            sequenceStep = (sequenceStep + 1 + remaining / length) and 0x07
        }
    }

    fun clockEnvelope() {
        envelope.clock()
    }

    fun clockLengthAndSweep() {
        lengthCounter.clock()
        sweep.clock(timerPeriod) { newPeriod ->
            timerPeriod = newPeriod
        }
    }

    fun output(): Int {
        if (!isEnabled) return 0
        if (lengthCounter.value == 0) return 0
        if (timerPeriod < 8) return 0
        if (sweep.isMuting(timerPeriod)) return 0

        val amplitude = envelope.value
        val dutyCycleBit = dutySequences[dutyCycle][sequenceStep]

        return dutyCycleBit * amplitude
    }

    fun disableChannel() {
        isEnabled = false
        lengthCounter.value = 0
    }

    fun getLengthCounterValue(): Int = lengthCounter.value

    fun saveState(out: DataOutput) {
        out.writeBoolean(isEnabled)
        out.writeInt(dutyCycle)
        out.writeInt(timerPeriod)
        out.writeInt(timerCounter)
        out.writeInt(sequenceStep)
        envelope.saveState(out)
        lengthCounter.saveState(out)
        sweep.saveState(out)
    }

    fun loadState(input: DataInput) {
        isEnabled = input.readBoolean()
        dutyCycle = input.readInt()
        timerPeriod = input.readInt()
        timerCounter = input.readInt()
        sequenceStep = input.readInt()
        envelope.loadState(input)
        lengthCounter.loadState(input)
        sweep.loadState(input)
    }
}
