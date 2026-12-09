package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte

class NopZp : Opcode(cycles = 3), ReadOpcode {
    override val addressing: Addressing = ZeroPage()
    override fun applyRead(@Suppress("UNUSED_PARAMETER") cpu: Cpu, @Suppress("UNUSED_PARAMETER") value: Byte) = Unit
    override val mnemonic = "NOP zp"
    override fun evaluate(cpu: Cpu) {
        ZeroPage().value(cpu)
        cpu.workCyclesLeft = 3
    }
}

class NopAbs : Opcode(cycles = 4), ReadOpcode {
    override val addressing: Addressing = Absolute()
    override fun applyRead(@Suppress("UNUSED_PARAMETER") cpu: Cpu, @Suppress("UNUSED_PARAMETER") value: Byte) = Unit
    override val mnemonic = "NOP abs"
    override fun evaluate(cpu: Cpu) {
        Absolute().value(cpu)
        cpu.workCyclesLeft = 4
    }
}

class NopAbsX : Opcode(cycles = 4), ReadOpcode {
    override val addressing: Addressing = Absolute(x = true)
    override fun applyRead(@Suppress("UNUSED_PARAMETER") cpu: Cpu, @Suppress("UNUSED_PARAMETER") value: Byte) = Unit
    override val mnemonic = "NOP abs,X"
    override fun evaluate(cpu: Cpu) {
        Absolute(x = true).value(cpu)
        cpu.workCyclesLeft = 4 + (if (cpu.pageBoundaryFlag) 1 else 0)
    }
}

class NopZpX : Opcode(cycles = 4), ReadOpcode {
    override val addressing: Addressing = ZeroPage(x = true)
    override fun applyRead(@Suppress("UNUSED_PARAMETER") cpu: Cpu, @Suppress("UNUSED_PARAMETER") value: Byte) = Unit
    override val mnemonic = "NOP zp,X"
    override fun evaluate(cpu: Cpu) {
        ZeroPage(x = true).value(cpu)
        cpu.workCyclesLeft = 4
    }
}

class NopImm : Opcode(cycles = 2), ReadOpcode {
    override val addressing: Addressing = Immediate
    override fun applyRead(@Suppress("UNUSED_PARAMETER") cpu: Cpu, @Suppress("UNUSED_PARAMETER") value: Byte) = Unit
    override val mnemonic = "NOP imm"
    override fun evaluate(cpu: Cpu) {
        cpu.readByteAtPC()
        cpu.workCyclesLeft = 2
    }
}

class Kil : Opcode(cycles = 2) {
    override val mnemonic = "KIL"
    override fun evaluate(cpu: Cpu) {
        cpu.idle = true
    }
}
