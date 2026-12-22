package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class TriangleChannel {
    private val lengthCounter = LengthCounter()

    var isEnabled: Boolean = false
    var controlFlag: Boolean = false
    var linearCounterReload: Int = 0
    var timerPeriod: Int = 0
    var timerCounter: Int = 0
    var sequenceStep: Int = 0
    var linearCounter: Int = 0
    var linearCounterReloadFlag: Boolean = false

    private val triangleSequence = intArrayOf(
        15, 14, 13, 12, 11, 10,  9,  8,  7,  6,  5,  4,  3,  2,  1,  0,
         0,  1,  2,  3,  4,  5,  6,  7,  8,  9, 10, 11, 12, 13, 14, 15
    )

    fun write4008(value: Byte) {
        controlFlag = value.isBitSet(7)
        linearCounterReload = value.toUnsignedInt() and 0x7F
        lengthCounter.halt = controlFlag
    }

    fun write400A(value: Byte) {
        timerPeriod = (timerPeriod and 0x700) or value.toUnsignedInt()
    }

    fun write400B(value: Byte) {
        val lengthLoad = (value.toUnsignedInt() shr 3) and 0x1F
        timerPeriod = (timerPeriod and 0x0FF) or ((value.toUnsignedInt() and 0x07) shl 8)

        if (isEnabled) {
            lengthCounter.loadCounter(lengthLoad)
        }

        timerCounter = timerPeriod
        linearCounterReloadFlag = true
    }

    fun clockTimer() {
        if (timerCounter > 0) {
            timerCounter--
        } else {
            timerCounter = timerPeriod

            if (lengthCounter.value > 0 && linearCounter > 0) {
                sequenceStep = (sequenceStep + 1) and 0x1F
            }
        }
    }

    internal fun clockTimer(clocks: Int) {
        if (timerCounter >= clocks) {
            timerCounter -= clocks
            return
        }
        val remaining = clocks - timerCounter - 1
        val length = timerPeriod + 1
        val reloads = 1 + remaining / length
        timerCounter = timerPeriod - remaining % length
        if (lengthCounter.value > 0 && linearCounter > 0) {
            sequenceStep = (sequenceStep + reloads) and 0x1F
        }
    }

    fun clockLinearCounter() {
        if (linearCounterReloadFlag) {
            linearCounter = linearCounterReload
        } else if (linearCounter > 0) {
            linearCounter--
        }

        if (!controlFlag) {
            linearCounterReloadFlag = false
        }
    }

    fun clockLength() {
        lengthCounter.clock()
    }

    fun output(): Int {
        if (!isEnabled) return 0

        return triangleSequence[sequenceStep]
    }

    fun disableChannel() {
        isEnabled = false
        lengthCounter.value = 0
    }

    fun getLengthCounterValue(): Int = lengthCounter.value

    fun saveState(out: DataOutput) {
        out.writeBoolean(isEnabled)
        out.writeBoolean(controlFlag)
        out.writeInt(linearCounterReload)
        out.writeInt(timerPeriod)
        out.writeInt(timerCounter)
        out.writeInt(sequenceStep)
        out.writeInt(linearCounter)
        out.writeBoolean(linearCounterReloadFlag)
        lengthCounter.saveState(out)
    }

    fun loadState(input: DataInput) {
        isEnabled = input.readBoolean()
        controlFlag = input.readBoolean()
        linearCounterReload = input.readInt()
        timerPeriod = input.readInt()
        timerCounter = input.readInt()
        sequenceStep = input.readInt()
        linearCounter = input.readInt()
        linearCounterReloadFlag = input.readBoolean()
        lengthCounter.loadState(input)
    }
}
