package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt

class Adc(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), ReadOpcode {
    override fun applyRead(cpu: Cpu, value: Byte) {
        val currentAccumulator = cpu.registers.accumulator
        var result = currentAccumulator.toUnsignedInt() + value.toUnsignedInt()
        if (cpu.processorStatus.carry) result++
        cpu.registers.accumulator = result.toSignedByte()
        cpu.processorStatus.carry = (result shr 8) != 0
        cpu.processorStatus.overflow =
            ((currentAccumulator.toUnsignedInt() xor value.toUnsignedInt()) and 0x80 == 0x00) &&
            ((currentAccumulator.toUnsignedInt() xor cpu.registers.accumulator.toUnsignedInt()) and 0x80 == 0x80)
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, addressing.value(cpu))

        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Sbc(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), ReadOpcode {
    override fun applyRead(cpu: Cpu, value: Byte) {
        val currentAccumulator = cpu.registers.accumulator
        var result = currentAccumulator.toUnsignedInt() - value.toUnsignedInt()
        if (!cpu.processorStatus.carry) result--
        cpu.registers.accumulator = (result and 0xFF).toSignedByte()
        cpu.processorStatus.carry = (result shr 8) == 0
        cpu.processorStatus.overflow =
            ((currentAccumulator.toUnsignedInt() xor value.toUnsignedInt()) and 0x80 == 0x80) &&
            ((currentAccumulator.toUnsignedInt() xor cpu.registers.accumulator.toUnsignedInt()) and 0x80 == 0x80)
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, addressing.value(cpu))

        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Compare(
    override val addressing: Addressing,
    val register: (Cpu) -> Byte,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), ReadOpcode {
    override fun applyRead(cpu: Cpu, value: Byte) {
        val reg = register(cpu).toUnsignedInt()
        val operand = value.toUnsignedInt()
        val result = reg - operand
        cpu.processorStatus.negative = result.toSignedByte().isBitSet(7)
        cpu.processorStatus.zero = result == 0
        cpu.processorStatus.carry = reg >= operand
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, addressing.value(cpu))
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Bit(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), ReadOpcode {
    override fun applyRead(cpu: Cpu, value: Byte) {
        val mem = value.toUnsignedInt()
        cpu.processorStatus.apply {
            zero = (mem and cpu.registers.accumulator.toUnsignedInt()) == 0
            negative = (mem and 0b10000000) != 0
            overflow = (mem and 0b01000000) != 0
        }
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, addressing.value(cpu))
        cpu.workCyclesLeft = cycles
    }
}
