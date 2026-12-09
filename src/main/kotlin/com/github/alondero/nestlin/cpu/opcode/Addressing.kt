package com.github.alondero.nestlin.cpu.opcode

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toUnsignedInt

sealed class Addressing {
    abstract fun value(cpu: Cpu): Byte

    abstract fun address(cpu: Cpu): Int

    open val isIndexed: Boolean get() = false
}

object Immediate : Addressing() {
    override fun value(cpu: Cpu): Byte = cpu.readByteAtPC()
    override fun address(cpu: Cpu): Int =
        throw UnsupportedOperationException("Immediate has no address")
}

data class ZeroPage(val x: Boolean = false, val y: Boolean = false) : Addressing() {
    override val isIndexed: Boolean get() = x || y

    override fun value(cpu: Cpu): Byte = cpu.memory[address(cpu)]
    override fun address(cpu: Cpu): Int {
        val base = cpu.readByteAtPC().toUnsignedInt()
        return if (x) (base + cpu.registers.indexX.toUnsignedInt()) and 0xFF
               else if (y) (base + cpu.registers.indexY.toUnsignedInt()) and 0xFF
               else base
    }
}

data class Absolute(val x: Boolean = false, val y: Boolean = false) : Addressing() {
    override val isIndexed: Boolean get() = x || y

    override fun value(cpu: Cpu): Byte = cpu.memory[address(cpu)]

    override fun address(cpu: Cpu): Int {
        val base = cpu.readShortAtPC().toUnsignedInt()
        val raw = if (x) base + cpu.registers.indexX.toUnsignedInt()
                  else if (y) base + cpu.registers.indexY.toUnsignedInt()
                  else base
        val effective = raw and 0xFFFF
        if ((x || y) && (effective and 0xFF00) != (base and 0xFF00)) {
            cpu.pageBoundaryFlag = true
        }
        return effective
    }
}

object IndirectX : Addressing() {
    override val isIndexed: Boolean get() = true

    override fun value(cpu: Cpu): Byte = cpu.memory[address(cpu)]
    override fun address(cpu: Cpu): Int {
        val zp = cpu.readByteAtPC().toUnsignedInt()
        val lo = cpu.memory[(zp + cpu.registers.indexX.toUnsignedInt()) and 0xFF]
        val hi = cpu.memory[(zp + cpu.registers.indexX.toUnsignedInt() + 1) and 0xFF]
        return lo.toUnsignedInt() or (hi.toUnsignedInt() shl 8)
    }
}

object IndirectY : Addressing() {
    override val isIndexed: Boolean get() = true

    override fun value(cpu: Cpu): Byte = cpu.memory[address(cpu)]
    override fun address(cpu: Cpu): Int {
        val zp = cpu.readByteAtPC().toUnsignedInt()
        val lo = cpu.memory[zp].toUnsignedInt()
        val hi = cpu.memory[(zp + 1) and 0xFF].toUnsignedInt()
        val base = lo or (hi shl 8)
        val effective = (base + cpu.registers.indexY.toUnsignedInt()) and 0xFFFF
        if ((effective and 0xFF00) != (base and 0xFF00)) {
            cpu.pageBoundaryFlag = true
        }
        return effective
    }
}