package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.github.alondero.nestlin.toUnsignedInt

sealed class Opcode(val cycles: Int) {
    abstract fun evaluate(cpu: Cpu)

    abstract val mnemonic: String
}

interface AddressedOpcode {
    val addressing: Addressing
}

interface ReadOpcode : AddressedOpcode {
    fun applyRead(cpu: Cpu, value: Byte)
}

interface StoreOpcode : AddressedOpcode {
    fun storeValue(cpu: Cpu, address: Int): Byte
}

interface RmwOpcode : AddressedOpcode {
    fun transformedValue(cpu: Cpu, original: Byte): Byte
    fun commitResult(cpu: Cpu, original: Byte, result: Byte)
}


class Branch(
    val condition: (Cpu) -> Boolean,
    override val mnemonic: String,
) : Opcode(cycles = 2) {
    override fun evaluate(cpu: Cpu) {
        if (condition(cpu)) {
            val previousCounter: Short = cpu.registers.programCounter.inc()

            cpu.registers.programCounter =
                (cpu.readByteAtPC() + cpu.registers.programCounter).toSignedShort()

            if (cpu.hasCrossedPageBoundary(previousCounter, cpu.registers.programCounter)) {
                cpu.pageBoundaryFlag = true
            }
            cpu.workCyclesLeft = 3 + (if (cpu.pageBoundaryFlag) 1 else 0)
            if ((previousCounter - 2).toSignedShort() == cpu.registers.programCounter) {
                cpu.idle = true
            }
        } else {
            cpu.registers.programCounter++
            cpu.workCyclesLeft = 2
        }
    }
}


class Flag(
    val setter: (Cpu) -> Unit,
    override val mnemonic: String,
) : Opcode(cycles = 2) {
    override fun evaluate(cpu: Cpu) {
        setter(cpu)
        cpu.workCyclesLeft = 2
    }
}

class Transfer(
    val from: (Cpu) -> Byte,
    val to: (Cpu, Byte) -> Unit,
    override val mnemonic: String,
) : Opcode(cycles = 2) {
    override fun evaluate(cpu: Cpu) {
        val value = from(cpu)
        cpu.processorStatus.resolveZeroAndNegativeFlags(value)
        to(cpu, value)
        cpu.workCyclesLeft = 2
    }
}

class TransferNoFlags(
    override val mnemonic: String,
) : Opcode(cycles = 2) {
    override fun evaluate(cpu: Cpu) {
        cpu.registers.stackPointer = cpu.registers.indexX
        cpu.workCyclesLeft = 2
    }
}

class RegisterIncDec(
    val register: (Cpu) -> Byte,
    val setter: (Cpu, Byte) -> Unit,
    val delta: Int,
    override val mnemonic: String,
) : Opcode(cycles = 2) {
    override fun evaluate(cpu: Cpu) {
        val result = ((register(cpu).toUnsignedInt() + delta) and 0xFF).toSignedByte()
        setter(cpu, result)
        cpu.processorStatus.resolveZeroAndNegativeFlags(result)
        cpu.workCyclesLeft = 2
    }
}

class AccShiftRotate(
    val operation: (Cpu) -> Unit,
    override val mnemonic: String,
) : Opcode(cycles = 2) {
    override fun evaluate(cpu: Cpu) {
        operation(cpu)
        cpu.workCyclesLeft = 2
    }
}

class Push(
    val source: (Cpu) -> Byte,
    override val mnemonic: String,
) : Opcode(cycles = 3) {
    override fun evaluate(cpu: Cpu) {
        cpu.push(source(cpu))
        cpu.workCyclesLeft = 3
    }
}


class NopImplied : Opcode(cycles = 2) {
    override val mnemonic = "NOP"
    override fun evaluate(cpu: Cpu) {
        cpu.workCyclesLeft = 2
    }
}

class Break : Opcode(cycles = 7) {
    override val mnemonic = "BRK"
    override fun evaluate(cpu: Cpu) {
        cpu.processorStatus.breakCommand = true
        cpu.registers.programCounter++
        cpu.registers.programCounter.toUnsignedInt().apply {
            cpu.push((this shr 8).toSignedByte())
            cpu.push((this and 0xFF).toSignedByte())
        }
        cpu.push(cpu.processorStatus.asByte())
        cpu.processorStatus.breakCommand = false
        cpu.registers.programCounter = cpu.memory[0xFFFE, 0xFFFF]
        cpu.processorStatus.interruptDisable = true
        cpu.workCyclesLeft = 7
    }
}
