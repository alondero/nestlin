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

    internal fun hasStandardWiring(nmiSource: NmiSource): Boolean = this.nmiSource === nmiSource && irqSources.size == 2 &&
        irqSources[0] is MapperIrqSource && irqSources[1] is ApuIrqSource

    override fun pendingInterrupt(idle: Boolean, interruptDisable: Boolean): InterruptKind? {
        val decision = InterruptPolicy.decide(
            nmiPending = nmiSource.nmiPending(),
            irqPending = irqSources.any { it.irqPending() },
            alreadyArmed = nmiArmed,
            interruptDisable = interruptDisable,
            idle = idle,
        )
        nmiArmed = decision.armed
        return decision.kind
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