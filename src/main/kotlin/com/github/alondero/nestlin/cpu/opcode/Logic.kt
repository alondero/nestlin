package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt

class Logic(
    override val addressing: Addressing,
    val op: (Int, Int) -> Int,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), ReadOpcode {
    override fun applyRead(cpu: Cpu, value: Byte) {
        val result = op(cpu.registers.accumulator.toUnsignedInt(), value.toUnsignedInt()).toSignedByte()
        cpu.registers.accumulator = result
        cpu.processorStatus.resolveZeroAndNegativeFlags(result)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, addressing.value(cpu))
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}
