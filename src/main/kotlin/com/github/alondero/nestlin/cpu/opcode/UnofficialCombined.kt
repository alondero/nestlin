package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt


class Dcp(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), RmwOpcode {
    override fun transformedValue(@Suppress("UNUSED_PARAMETER") cpu: Cpu, original: Byte): Byte =
        ((original.toUnsignedInt() - 1) and 0xFF).toSignedByte()

    override fun commitResult(cpu: Cpu, @Suppress("UNUSED_PARAMETER") original: Byte, result: Byte) {
        val comparison = cpu.registers.accumulator.toUnsignedInt() - result.toUnsignedInt()
        cpu.processorStatus.carry = comparison >= 0
        cpu.processorStatus.zero = comparison == 0
        cpu.processorStatus.negative = comparison.toSignedByte().isBitSet(7)
    }

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        val original = cpu.memory[addr]
        val result = transformedValue(cpu, original)
        cpu.memory[addr] = result
        commitResult(cpu, original, result)
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Isc(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), RmwOpcode {
    override fun transformedValue(@Suppress("UNUSED_PARAMETER") cpu: Cpu, original: Byte): Byte =
        ((original.toUnsignedInt() + 1) and 0xFF).toSignedByte()

    override fun commitResult(cpu: Cpu, @Suppress("UNUSED_PARAMETER") original: Byte, result: Byte) {
        val currentAccumulator = cpu.registers.accumulator
        var value = currentAccumulator.toUnsignedInt() - result.toUnsignedInt()
        if (!cpu.processorStatus.carry) value--
        cpu.registers.accumulator = (value and 0xFF).toSignedByte()
        cpu.processorStatus.carry = (value shr 8) == 0
        cpu.processorStatus.overflow =
            ((currentAccumulator.toUnsignedInt() xor result.toUnsignedInt()) and 0x80 == 0x80) &&
            ((currentAccumulator.toUnsignedInt() xor cpu.registers.accumulator.toUnsignedInt()) and 0x80 == 0x80)
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        val original = cpu.memory[addr]
        val result = transformedValue(cpu, original)
        cpu.memory[addr] = result
        commitResult(cpu, original, result)
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Rla(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), RmwOpcode {
    override fun transformedValue(cpu: Cpu, original: Byte): Byte =
        ((original.toUnsignedInt() shl 1) or if (cpu.processorStatus.carry) 1 else 0).toSignedByte()

    override fun commitResult(cpu: Cpu, original: Byte, result: Byte) {
        cpu.processorStatus.carry = original.isBitSet(7)
        cpu.registers.accumulator = (cpu.registers.accumulator.toUnsignedInt() and result.toUnsignedInt()).toSignedByte()
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        val original = cpu.memory[addr]
        val rotated = transformedValue(cpu, original)
        cpu.memory[addr] = rotated
        commitResult(cpu, original, rotated)
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Rra(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), RmwOpcode {
    override fun transformedValue(cpu: Cpu, original: Byte): Byte =
        ((original.toUnsignedInt() shr 1) or if (cpu.processorStatus.carry) 0x80 else 0).toSignedByte()

    override fun commitResult(cpu: Cpu, original: Byte, result: Byte) {
        cpu.processorStatus.carry = original.isBitSet(0)
        val currentAccumulator = cpu.registers.accumulator
        var value = currentAccumulator.toUnsignedInt() + result.toUnsignedInt()
        if (cpu.processorStatus.carry) value++
        cpu.registers.accumulator = value.toSignedByte()
        cpu.processorStatus.carry = (value shr 8) != 0
        cpu.processorStatus.overflow =
            ((currentAccumulator.toUnsignedInt() xor result.toUnsignedInt()) and 0x80 == 0) &&
            ((currentAccumulator.toUnsignedInt() xor cpu.registers.accumulator.toUnsignedInt()) and 0x80 != 0)
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        val original = cpu.memory[addr]
        val rotated = transformedValue(cpu, original)
        cpu.memory[addr] = rotated
        commitResult(cpu, original, rotated)
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Slo(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), RmwOpcode {
    override fun transformedValue(@Suppress("UNUSED_PARAMETER") cpu: Cpu, original: Byte): Byte =
        ((original.toUnsignedInt() shl 1) and 0xFF).toSignedByte()

    override fun commitResult(cpu: Cpu, original: Byte, result: Byte) {
        cpu.processorStatus.carry = original.isBitSet(7)
        cpu.registers.accumulator = (cpu.registers.accumulator.toUnsignedInt() or result.toUnsignedInt()).toSignedByte()
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        val original = cpu.memory[addr]
        val shifted = transformedValue(cpu, original)
        cpu.memory[addr] = shifted
        commitResult(cpu, original, shifted)
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Sre(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), RmwOpcode {
    override fun transformedValue(@Suppress("UNUSED_PARAMETER") cpu: Cpu, original: Byte): Byte =
        (original.toUnsignedInt() shr 1).toSignedByte()

    override fun commitResult(cpu: Cpu, original: Byte, result: Byte) {
        cpu.processorStatus.carry = original.isBitSet(0)
        cpu.registers.accumulator = (cpu.registers.accumulator.toUnsignedInt() xor result.toUnsignedInt()).toSignedByte()
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        val original = cpu.memory[addr]
        val shifted = transformedValue(cpu, original)
        cpu.memory[addr] = shifted
        commitResult(cpu, original, shifted)
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Anc : Opcode(cycles = 2), ReadOpcode {
    override val addressing: Addressing = Immediate
    override val mnemonic = "ANC #imm"

    override fun applyRead(cpu: Cpu, value: Byte) {
        val result = (cpu.registers.accumulator.toUnsignedInt() and value.toUnsignedInt()).toSignedByte()
        cpu.registers.accumulator = result
        cpu.processorStatus.resolveZeroAndNegativeFlags(result)
        cpu.processorStatus.carry = result.isBitSet(7)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, cpu.readByteAtPC())
        cpu.workCyclesLeft = 2
    }
}

class Axs : Opcode(cycles = 2), ReadOpcode {
    override val addressing: Addressing = Immediate
    override val mnemonic = "AXS #imm"

    override fun applyRead(cpu: Cpu, value: Byte) {
        val base = cpu.registers.accumulator.toUnsignedInt() and cpu.registers.indexX.toUnsignedInt()
        val operand = value.toUnsignedInt()
        val result = (base - operand) and 0xFF
        cpu.registers.indexX = result.toSignedByte()
        cpu.processorStatus.carry = base >= operand
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.indexX)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, cpu.readByteAtPC())
        cpu.workCyclesLeft = 2
    }
}

class Alr : Opcode(cycles = 2), ReadOpcode {
    override val addressing: Addressing = Immediate
    override fun applyRead(cpu: Cpu, value: Byte) {
        val andResult = cpu.registers.accumulator.toUnsignedInt() and value.toUnsignedInt()
        cpu.processorStatus.carry = (andResult and 1) != 0
        cpu.registers.accumulator = (andResult shr 1).toSignedByte()
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }
    override val mnemonic = "ALR"
    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, cpu.readByteAtPC())
        cpu.workCyclesLeft = 2
    }
}

class Arr : Opcode(cycles = 2), ReadOpcode {
    override val addressing: Addressing = Immediate
    override fun applyRead(cpu: Cpu, value: Byte) {
        val oldCarry = cpu.processorStatus.carry
        val andResult = cpu.registers.accumulator.toUnsignedInt() and value.toUnsignedInt()
        val rotated = (andResult shr 1) or if (oldCarry) 0x80 else 0
        cpu.registers.accumulator = rotated.toSignedByte()
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
        val bit6 = (rotated and 0x40) != 0
        val bit5 = (rotated and 0x20) != 0
        cpu.processorStatus.carry = bit6
        cpu.processorStatus.overflow = bit6 != bit5
    }
    override val mnemonic = "ARR"
    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, cpu.readByteAtPC())
        cpu.workCyclesLeft = 2
    }
}
