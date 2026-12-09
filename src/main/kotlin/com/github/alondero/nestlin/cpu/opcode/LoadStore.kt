package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt

class Load(
    override val addressing: Addressing,
    val setter: (Cpu, Byte) -> Unit,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), ReadOpcode {
    override fun applyRead(cpu: Cpu, value: Byte) {
        setter(cpu, value)
        cpu.processorStatus.resolveZeroAndNegativeFlags(value)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, addressing.value(cpu))
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Store(
    override val addressing: Addressing,
    val source: (Cpu) -> Byte,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), StoreOpcode {
    override fun storeValue(cpu: Cpu, @Suppress("UNUSED_PARAMETER") address: Int): Byte = source(cpu)

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        cpu.memory[addr] = storeValue(cpu, addr)
        cpu.workCyclesLeft = cycles
    }
}
