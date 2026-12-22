package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.isBitSet
import java.io.DataInput
import java.io.DataOutput

class FrameCounter {
    enum class Mode {
        FOUR_STEP,
        FIVE_STEP
    }

    var mode: Mode = Mode.FOUR_STEP
    var irqInhibit: Boolean = false
    var step: Int = 0
    var cyclesSinceReset: Int = 0

    var region: Region = Region.NTSC

    private var pendingMode: Mode? = null
    private var cyclesToReset: Int = 0

    private val fourStepSequence get() = region.apuFourStepSequence
    private val fiveStepSequence get() = region.apuFiveStepSequence

    fun pendingModeForTest(): Mode? = pendingMode

    fun cyclesToResetForTest(): Int = cyclesToReset

    data class Result(
        val quarterFrame: Boolean,
        val halfFrame: Boolean,
        val irq: Boolean,
        val resetClock: Boolean = false
    )

    fun tick(): Result {
        var quarterFrameClock = false
        var halfFrameClock = false
        var irq = false
        var resetClock = false

        if (pendingMode != null) {
            cyclesToReset--
            if (cyclesToReset <= 0) {
                val installedMode = pendingMode!!
                pendingMode = null
                cyclesToReset = 0
                mode = installedMode
                step = 0
                cyclesSinceReset = 0
                if (installedMode == Mode.FIVE_STEP) {
                    resetClock = true
                }
            }
        }

        cyclesSinceReset++

        val sequence = if (mode == Mode.FOUR_STEP) fourStepSequence else fiveStepSequence

        while (step < sequence.size && cyclesSinceReset >= sequence[step]) {
            when (step) {
                0 -> {
                    quarterFrameClock = true
                }
                1 -> {
                    quarterFrameClock = true
                    halfFrameClock = true
                }
                2 -> {
                    quarterFrameClock = true
                }
                3 -> {
                    if (mode == Mode.FOUR_STEP) {
                        quarterFrameClock = true
                        halfFrameClock = true
                        if (!irqInhibit) {
                            irq = true
                        }
                    }
                }
                4 -> {
                    quarterFrameClock = true
                    halfFrameClock = true
                }
            }
            step++
        }

        if (cyclesSinceReset >= maxCycles()) {
            step = 0
            cyclesSinceReset = 0
        }

        return Result(quarterFrameClock, halfFrameClock, irq, resetClock)
    }

    internal fun cyclesUntilEvent(): Int {
        val sequence = if (mode == Mode.FOUR_STEP) fourStepSequence else fiveStepSequence
        var next = maxCycles() - cyclesSinceReset
        if (step < sequence.size) next = minOf(next, sequence[step] - cyclesSinceReset)
        if (pendingMode != null) next = minOf(next, cyclesToReset)
        return next
    }

    internal fun cyclesUntilIrq(): Int = when {
        pendingMode != null -> cyclesToReset
        irqInhibit || mode != Mode.FOUR_STEP -> Int.MAX_VALUE
        step <= 3 -> fourStepSequence[3] - cyclesSinceReset
        else -> maxCycles() - cyclesSinceReset
    }

    internal fun skipQuietCycles(cycles: Int) {
        cyclesSinceReset += cycles
        if (pendingMode != null) cyclesToReset -= cycles
    }

    fun write4017(value: Byte, cpuCycle: Int): Boolean {
        val newMode = if (value.isBitSet(7)) Mode.FIVE_STEP else Mode.FOUR_STEP
        irqInhibit = value.isBitSet(6)
        pendingMode = newMode
        cyclesToReset = if (cpuCycle % 2 == 0) 3 else 4
        return newMode == Mode.FIVE_STEP
    }

    fun write4017(value: Byte): Boolean = write4017(value, cpuCycle = 0)

    fun reset() {
        step = 0
        cyclesSinceReset = 0
        pendingMode = null
        cyclesToReset = 0
    }

    fun maxCycles(): Int = if (mode == Mode.FOUR_STEP) region.apuFourStepMaxCycles else region.apuFiveStepMaxCycles

    fun saveState(out: DataOutput, version: Int = SaveState.VERSION) {
        out.writeInt(mode.ordinal)
        out.writeBoolean(irqInhibit)
        out.writeInt(step)
        out.writeInt(cyclesSinceReset)
        if (version >= 12) {
            out.writeBoolean(pendingMode != null)
            if (pendingMode != null) {
                out.writeInt(pendingMode!!.ordinal)
                out.writeInt(cyclesToReset)
            }
        }
    }

    fun loadState(input: DataInput, version: Int = SaveState.VERSION) {
        mode = Mode.entries[input.readInt()]
        irqInhibit = input.readBoolean()
        step = input.readInt()
        cyclesSinceReset = input.readInt()
        if (version >= 12) {
            val hasPending = input.readBoolean()
            if (hasPending) {
                pendingMode = Mode.entries[input.readInt()]
                cyclesToReset = input.readInt()
            } else {
                pendingMode = null
                cyclesToReset = 0
            }
        } else {
            pendingMode = null
            cyclesToReset = 0
        }
    }
}