package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.apu.ExpansionAudioChannel
import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput


class Vrc6Pulse : ExpansionAudioChannel {
    private var volume = 0
    private var duty = 0
    private var ignoreDuty = false
    private var period = 0
    private var enabled = false
    private var step = 0xF
    private var timer = 0

    internal var periodShift = 0

    internal var halt = false

    fun write4000(value: Byte) {
        val v = value.toUnsignedInt()
        ignoreDuty = (v and 0x80) != 0
        duty = (v shr 4) and 0x07
        volume = v and 0x0F
    }

    fun write4001(value: Byte) {
        period = (period and 0xF00) or value.toUnsignedInt()
    }

    fun write4002(value: Byte) {
        val v = value.toUnsignedInt()
        period = (period and 0x0FF) or ((v and 0x0F) shl 8)
        val newEnabled = (v and 0x80) != 0
        if (!newEnabled) {
            step = 0xF
        }
        enabled = newEnabled
    }

    override fun tick(cycles: Int) {
        if (halt || !enabled) return
        val effectivePeriod = (period shr periodShift) + 1
        timer -= cycles
        while (timer <= 0) {
            timer += effectivePeriod
            step = if (step == 0) 0xF else step - 1
        }
    }

    fun rawOutput(): Int {
        if (!enabled) return 0
        return if (ignoreDuty || step <= duty) volume else 0
    }

    override fun currentSample(): Float = rawOutput() / 15.0f

    fun saveState(out: DataOutput) {
        out.writeInt(volume)
        out.writeInt(duty)
        out.writeBoolean(ignoreDuty)
        out.writeInt(period)
        out.writeBoolean(enabled)
        out.writeInt(step)
        out.writeInt(timer)
        out.writeInt(periodShift)
        out.writeBoolean(halt)
    }

    fun loadState(input: DataInput) {
        volume = input.readInt()
        duty = input.readInt()
        ignoreDuty = input.readBoolean()
        period = input.readInt()
        enabled = input.readBoolean()
        step = input.readInt()
        timer = input.readInt()
        periodShift = input.readInt()
        halt = input.readBoolean()
    }
}

class Vrc6Saw : ExpansionAudioChannel {
    private var rate = 0
    private var period = 0
    private var enabled = false
    private var accumulator = 0
    private var steps = 0
    private var dividerPhase = false
    private var timer = 0

    internal var periodShift = 0
    internal var halt = false

    fun writeB000(value: Byte) {
        rate = value.toUnsignedInt() and 0x3F
    }

    fun writeB001(value: Byte) {
        period = (period and 0xF00) or value.toUnsignedInt()
    }

    fun writeB002(value: Byte) {
        val v = value.toUnsignedInt()
        period = (period and 0x0FF) or ((v and 0x0F) shl 8)
        enabled = (v and 0x80) != 0
        if (!enabled) {
            accumulator = 0
            steps = 0
        }
    }

    override fun tick(cycles: Int) {
        if (halt) return
        val effectivePeriod = (period shr periodShift) + 1
        var c = cycles
        while (c > 0) {
            c--
            timer--
            if (timer > 0) continue
            timer = effectivePeriod
            dividerPhase = !dividerPhase
            if (!dividerPhase) continue
            if (!enabled) continue
            if (steps == 6) {
                accumulator = 0
                steps = 0
            } else {
                accumulator = (accumulator + rate) and 0xFF
                steps++
            }
        }
    }

    fun rawOutput(): Int = if (enabled) (accumulator ushr 3) else 0

    override fun currentSample(): Float = rawOutput() / 31.0f

    fun saveState(out: DataOutput) {
        out.writeInt(rate)
        out.writeInt(period)
        out.writeBoolean(enabled)
        out.writeInt(accumulator)
        out.writeInt(steps)
        out.writeBoolean(dividerPhase)
        out.writeInt(timer)
        out.writeInt(periodShift)
        out.writeBoolean(halt)
    }

    fun loadState(input: DataInput) {
        rate = input.readInt()
        period = input.readInt()
        enabled = input.readBoolean()
        accumulator = input.readInt()
        steps = input.readInt()
        dividerPhase = input.readBoolean()
        timer = input.readInt()
        periodShift = input.readInt()
        halt = input.readBoolean()
    }
}

internal class Vrc6FrequencyControl {
    var halt = false
        private set
    var periodShift = 0
        private set

    fun write9003(value: Byte) {
        val v = value.toUnsignedInt()
        halt = v.isBitSet(0)
        periodShift = when {
            v.isBitSet(2) -> 8
            v.isBitSet(1) -> 4
            else -> 0
        }
    }

    fun saveState(out: DataOutput) {
        var b = 0
        if (halt) b = b or 0x01
        when (periodShift) {
            4 -> b = b or 0x02
            8 -> b = b or 0x04
        }
        out.writeByte(b)
    }

    fun loadState(input: DataInput) {
        write9003(input.readByte())
    }
}

