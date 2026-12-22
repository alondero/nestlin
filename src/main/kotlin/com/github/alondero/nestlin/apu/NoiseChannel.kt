package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class NoiseChannel {
    private val envelope = Envelope()
    private val lengthCounter = LengthCounter()

    var isEnabled: Boolean = false
    var modeFlag: Boolean = false
    var period: Int = 0
    var timerCounter: Int = 0
    var shiftRegister: Int = 1

    var region: Region = Region.NTSC
    private val noisePeriodTable get() = region.noisePeriods

    fun write400C(value: Byte) {
        val loopHaltFlag = value.isBitSet(5)
        lengthCounter.halt = loopHaltFlag
        envelope.loop = loopHaltFlag
        envelope.constantVolume = value.isBitSet(4)
        envelope.volume = value.toUnsignedInt() and 0x0F
    }

    fun write400E(value: Byte) {
        modeFlag = value.isBitSet(7)
        period = value.toUnsignedInt() and 0x0F
    }

    fun write400F(value: Byte) {
        val lengthLoad = (value.toUnsignedInt() shr 3) and 0x1F

        if (isEnabled) {
            lengthCounter.loadCounter(lengthLoad)
        }

        timerCounter = noisePeriodTable[period] / 2
        envelope.startFlag = true
    }

    fun clockTimer() {
        if (timerCounter > 0) {
            timerCounter--
        }

        if (timerCounter == 0) {
            timerCounter = noisePeriodTable[period] / 2

            val feedback = if (modeFlag) {
                (shiftRegister and 1) xor ((shiftRegister shr 6) and 1)
            } else {
                (shiftRegister and 1) xor ((shiftRegister shr 1) and 1)
            }

            shiftRegister = (shiftRegister shr 1) or (feedback shl 14)
        }
    }

    internal fun clockTimer(clocks: Int) {
        var remaining = clocks
        while (remaining > 0) {
            if (timerCounter > remaining) {
                timerCounter -= remaining
                return
            }
            remaining -= maxOf(timerCounter, 1)
            timerCounter = 1
            clockTimer()
        }
    }

    fun clockEnvelope() {
        envelope.clock()
    }

    fun clockLength() {
        lengthCounter.clock()
    }

    fun output(): Int {
        if (!isEnabled) return 0
        if (lengthCounter.value == 0) return 0
        if ((shiftRegister and 1) == 1) return 0

        return envelope.value
    }

    fun disableChannel() {
        isEnabled = false
        lengthCounter.value = 0
    }

    fun getLengthCounterValue(): Int = lengthCounter.value

    fun saveState(out: DataOutput) {
        out.writeBoolean(isEnabled)
        out.writeBoolean(modeFlag)
        out.writeInt(period)
        out.writeInt(timerCounter)
        out.writeInt(shiftRegister)
        envelope.saveState(out)
        lengthCounter.saveState(out)
    }

    fun loadState(input: DataInput) {
        isEnabled = input.readBoolean()
        modeFlag = input.readBoolean()
        period = input.readInt()
        timerCounter = input.readInt()
        shiftRegister = input.readInt()
        envelope.loadState(input)
        lengthCounter.loadState(input)
    }
}
