package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.github.alondero.nestlin.toUnsignedInt

class Jump(
    override val mnemonic: String,
) : Opcode(cycles = 3) {
    override fun evaluate(cpu: Cpu) {
        val pcBefore = cpu.registers.programCounter
        cpu.registers.programCounter = cpu.readShortAtPC()

        if (cpu.registers.programCounter == (pcBefore - 1).toSignedShort()) {
            cpu.idle = true
        }
        cpu.workCyclesLeft = 3
    }
}

class JumpIndirect(
    override val mnemonic: String,
) : Opcode(cycles = 5) {
    override fun evaluate(cpu: Cpu) {
        val pcBefore = cpu.registers.programCounter
        val ptr = cpu.readShortAtPC().toUnsignedInt()
        val hiByte = cpu.memory[(ptr and 0xff00) or ((ptr + 1) and 0x00ff)]
        cpu.registers.programCounter =
            ((hiByte.toUnsignedInt() shl 8) or cpu.memory[ptr].toUnsignedInt()).toSignedShort()

        if (cpu.registers.programCounter == (pcBefore - 1).toSignedShort()) {
            cpu.idle = true
        }
        cpu.workCyclesLeft = 5
    }
}

class JumpToSubroutine : Opcode(cycles = 6) {
    override val mnemonic = "JSR"
    override fun evaluate(cpu: Cpu) {
        val target = cpu.readShortAtPC()
        val returnAddr = cpu.registers.programCounter.dec().toUnsignedInt()
        cpu.push((returnAddr shr 8).toSignedByte())
        cpu.push((returnAddr and 0xFF).toSignedByte())
        cpu.registers.programCounter = target
        cpu.workCyclesLeft = 6
    }
}

class ReturnFromSubroutine : Opcode(cycles = 6) {
    override val mnemonic = "RTS"
    override fun evaluate(cpu: Cpu) {
        val lowByte = cpu.pop().toUnsignedInt()
        val highByte = cpu.pop().toUnsignedInt()
        cpu.registers.programCounter = (((lowByte and 0xff) or (highByte shl 8)) + 1).toSignedShort()
        cpu.workCyclesLeft = 6
    }
}

class ReturnFromInterrupt : Opcode(cycles = 6) {
    override val mnemonic = "RTI"
    override fun evaluate(cpu: Cpu) {
        cpu.processorStatus.toFlags(cpu.pop())
        cpu.registers.programCounter =
            (cpu.pop().toUnsignedInt() or (cpu.pop().toUnsignedInt() shl 8)).toSignedShort()
        cpu.workCyclesLeft = 6
    }
}

class Pull(
    val setter: (Cpu, Byte) -> Unit,
    val resolvesFlags: Boolean,
    override val mnemonic: String,
) : Opcode(cycles = 4) {
    override fun evaluate(cpu: Cpu) {
        val value = cpu.pop()
        setter(cpu, value)
        if (resolvesFlags) cpu.processorStatus.resolveZeroAndNegativeFlags(value)
        cpu.workCyclesLeft = 4
    }
}