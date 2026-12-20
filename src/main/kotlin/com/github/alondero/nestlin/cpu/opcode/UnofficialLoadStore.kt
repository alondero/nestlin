package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt

class Lax(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), ReadOpcode {
    override fun applyRead(cpu: Cpu, value: Byte) {
        cpu.registers.accumulator = value
        cpu.registers.indexX = value
        cpu.processorStatus.resolveZeroAndNegativeFlags(value)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, addressing.value(cpu))
        cpu.workCyclesLeft = cycles + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Sax(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), StoreOpcode {
    override fun storeValue(cpu: Cpu, @Suppress("UNUSED_PARAMETER") address: Int): Byte =
        (cpu.registers.accumulator.toUnsignedInt() and cpu.registers.indexX.toUnsignedInt()).toSignedByte()

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        cpu.memory[addr] = storeValue(cpu, addr)
        cpu.workCyclesLeft = cycles
    }
}

class Ahx(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), StoreOpcode {
    override fun storeValue(cpu: Cpu, @Suppress("UNUSED_PARAMETER") address: Int): Byte =
        (cpu.registers.accumulator.toUnsignedInt() and cpu.registers.indexX.toUnsignedInt()).toSignedByte()

    override fun evaluate(cpu: Cpu) {
        val value = (cpu.registers.accumulator.toUnsignedInt() and
                     cpu.registers.indexX.toUnsignedInt()).toSignedByte()
        cpu.memory[addressing.address(cpu)] = value
        cpu.workCyclesLeft = this.cycles
    }
}

class Xaa : Opcode(cycles = 2), ReadOpcode {
    override val addressing: Addressing = Immediate
    override val mnemonic = "XAA #imm"

    override fun applyRead(cpu: Cpu, value: Byte) {
        cpu.registers.accumulator =
            (cpu.registers.indexX.toUnsignedInt() and value.toUnsignedInt()).toSignedByte()
        cpu.processorStatus.resolveZeroAndNegativeFlags(cpu.registers.accumulator)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, cpu.readByteAtPC())
        cpu.workCyclesLeft = 2
    }
}

class LaxImmediate : Opcode(cycles = 2), ReadOpcode {
    override val addressing: Addressing = Immediate
    override val mnemonic = "LAX #imm"

    override fun applyRead(cpu: Cpu, value: Byte) {
        cpu.registers.accumulator = value
        cpu.registers.indexX = value
        cpu.processorStatus.resolveZeroAndNegativeFlags(value)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, cpu.readByteAtPC())
        cpu.workCyclesLeft = 2
    }
}

class Las(
    override val addressing: Addressing,
    override val mnemonic: String,
) : Opcode(cycles = 4), ReadOpcode {
    override fun applyRead(cpu: Cpu, value: Byte) {
        cpu.registers.accumulator = value
        cpu.registers.indexX = value
        cpu.registers.stackPointer = value
        cpu.processorStatus.resolveZeroAndNegativeFlags(value)
    }

    override fun evaluate(cpu: Cpu) {
        applyRead(cpu, addressing.value(cpu))
        cpu.workCyclesLeft = 4 + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class Tas(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), StoreOpcode {
    override fun storeValue(cpu: Cpu, address: Int): Byte {
        cpu.registers.stackPointer = cpu.registers.accumulator
        return (cpu.registers.accumulator.toUnsignedInt() and cpu.registers.indexX.toUnsignedInt() and
            (((address shr 8) + 1) and 0xFF)).toSignedByte()
    }

    override fun evaluate(cpu: Cpu) {
        cpu.registers.stackPointer = cpu.registers.accumulator
        @Suppress("UNUSED_VARIABLE") val addr = addressing.address(cpu)
        cpu.workCyclesLeft = cycles
    }
}

class Shx(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), StoreOpcode {
    override fun storeValue(cpu: Cpu, address: Int): Byte =
        (cpu.registers.indexX.toUnsignedInt() and (((address shr 8) + 1) and 0xFF)).toSignedByte()

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        cpu.memory[addr] = storeValue(cpu, addr)
        cpu.workCyclesLeft = cycles
    }
}

class Shy(
    override val addressing: Addressing,
    cycles: Int,
    override val mnemonic: String,
) : Opcode(cycles), StoreOpcode {
    override fun storeValue(cpu: Cpu, address: Int): Byte =
        (cpu.registers.indexY.toUnsignedInt() and (((address shr 8) + 1) and 0xFF)).toSignedByte()

    override fun evaluate(cpu: Cpu) {
        val addr = addressing.address(cpu)
        cpu.memory[addr] = storeValue(cpu, addr)
        cpu.workCyclesLeft = cycles
    }
}
