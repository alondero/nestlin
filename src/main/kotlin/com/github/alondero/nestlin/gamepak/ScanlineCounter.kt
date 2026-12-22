package com.github.alondero.nestlin.gamepak

import java.io.DataInput
import java.io.DataOutput

class ScanlineCounter {
    private var irqLatch = 0
    private var irqReload = false
    private var irqEnabled = false
    private var irqCounter = 0
    private var irqPending = false
    private var reloadPlusOne = false
    private var cpuCycleMode = false

    fun writeLatch(value: Int) {
        irqLatch = value and 0xFF
    }

    fun triggerReload() {
        irqReload = true
    }

    fun setEnabled(enabled: Boolean) {
        irqEnabled = enabled
        if (!enabled) {
            irqPending = false
        }
    }

    fun setReloadPlusOne(enabled: Boolean) {
        reloadPlusOne = enabled
    }

    fun setCpuCycleMode(enabled: Boolean) {
        cpuCycleMode = enabled
    }

    fun isCpuCycleMode(): Boolean = cpuCycleMode

    fun clock() {
        if (reloadPlusOne) {
            when {
                irqReload -> {
                    irqCounter = (if (irqLatch <= 1) irqLatch + 1 else irqLatch + 2) and 0xFF
                    irqReload = false
                }
                irqCounter == 0 -> irqCounter = (irqLatch + 1) and 0xFF
                else -> {
                    irqCounter = (irqCounter - 1) and 0xFF
                    if (irqCounter == 0 && irqEnabled) irqPending = true
                }
            }
        } else {
            if (irqCounter == 0 || irqReload) {
                irqCounter = irqLatch
                irqReload = false
            } else {
                irqCounter--
            }
            if (irqCounter == 0 && irqEnabled) {
                irqPending = true
            }
        }
    }

    fun isIrqPending(): Boolean = irqPending

    internal fun clocksUntilIrq(): Int = when {
        !irqEnabled || irqPending -> Int.MAX_VALUE
        reloadPlusOne -> 1
        irqReload || irqCounter == 0 -> irqLatch + 1
        else -> irqCounter
    }

    fun acknowledgeIrq() {
        irqPending = false
    }

    fun irqLatchValue(): Int = irqLatch
    fun irqCounterValue(): Int = irqCounter
    fun isIrqEnabled(): Boolean = irqEnabled

    fun saveState(out: DataOutput) {
        out.writeInt(irqLatch)
        out.writeBoolean(irqReload)
        out.writeBoolean(irqEnabled)
        out.writeInt(irqCounter)
        out.writeBoolean(irqPending)
    }

    fun loadState(input: DataInput) {
        irqLatch = input.readInt()
        irqReload = input.readBoolean()
        irqEnabled = input.readBoolean()
        irqCounter = input.readInt()
        irqPending = input.readBoolean()
    }
}
