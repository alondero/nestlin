package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Apu
import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.ppu.PpuAddressedMemory
import java.io.DataInput
import java.io.DataOutput

enum class InterruptKind { NMI, IRQ }

interface NmiSource {
    fun nmiPending(): Boolean
    fun acknowledgeNmi()
}

interface IrqSource {
    fun irqPending(): Boolean
    fun acknowledgeIrq() {}
}

interface InterruptController {
    fun pendingInterrupt(idle: Boolean, interruptDisable: Boolean = false): InterruptKind?

    fun acknowledge(kind: InterruptKind)

    fun saveState(out: DataOutput) {}
    fun loadState(input: DataInput) {}
}

class NesInterruptController(
    private val nmiSource: NmiSource,
    private val irqSources: List<IrqSource>,
) : InterruptController {

    var nmiArmed: Boolean = false
        private set

    override fun pendingInterrupt(idle: Boolean, interruptDisable: Boolean): InterruptKind? {
        if (!nmiSource.nmiPending()) {
            nmiArmed = false
            if (interruptDisable) return null
            for (i in irqSources.indices) {
                if (irqSources[i].irqPending()) return InterruptKind.IRQ
            }
            return null
        }
        if (!nmiArmed && !idle) {
            nmiArmed = true
            return null
        }
        return InterruptKind.NMI
    }

    override fun acknowledge(kind: InterruptKind) {
        when (kind) {
            InterruptKind.NMI -> {
                nmiArmed = false
                nmiSource.acknowledgeNmi()
            }
            InterruptKind.IRQ -> {
                for (i in irqSources.indices) {
                    irqSources[i].acknowledgeIrq()
                }
            }
        }
    }

    override fun saveState(out: DataOutput) {
        out.writeBoolean(nmiArmed)
    }

    override fun loadState(input: DataInput) {
        nmiArmed = input.readBoolean()
    }
}


class MapperIrqSource(private val memory: Memory) : IrqSource {
    override fun irqPending(): Boolean = memory.mapper?.isIrqPending() ?: false
    override fun acknowledgeIrq() { memory.mapper?.acknowledgeIrq() }
}

class ApuIrqSource(private val apu: Apu) : IrqSource {
    override fun irqPending(): Boolean = apu.isIrqPending()
}

fun defaultInterruptController(memory: Memory): NesInterruptController =
    NesInterruptController(
        nmiSource = memory.ppuAddressedMemory,
        irqSources = listOf(MapperIrqSource(memory), ApuIrqSource(memory.apu)),
    )