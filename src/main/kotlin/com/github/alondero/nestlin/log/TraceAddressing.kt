package com.github.alondero.nestlin.log

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toUnsignedInt

internal class TraceAddressing(private val cpu: Cpu) {

    data class IndirectXResolution(
        val operand: Int,
        val pointer: Int,
        val address: Int,
        val value: Byte,
    )

    data class IndirectYResolution(
        val operand: Int,
        val baseAddress: Int,
        val address: Int,
        val value: Byte,
    )

    data class IndexedResolution(
        val baseAddress: Int,
        val address: Int,
        val value: Byte,
    )

    fun indirectX(): IndirectXResolution {
        val operand = operand8()
        val pointer = (operand + cpu.registers.indexX.toUnsignedInt()) and 0xFF
        val address = zeroPageWord(pointer)
        return IndirectXResolution(operand, pointer, address, read(address))
    }

    fun indirectY(): IndirectYResolution {
        val operand = operand8()
        val baseAddress = zeroPageWord(operand)
        val address = (baseAddress + cpu.registers.indexY.toUnsignedInt()) and 0xFFFF
        return IndirectYResolution(operand, baseAddress, address, read(address))
    }

    fun absoluteIndexed(x: Boolean): IndexedResolution {
        val baseAddress = operand16()
        val index = if (x) cpu.registers.indexX.toUnsignedInt() else cpu.registers.indexY.toUnsignedInt()
        val address = (baseAddress + index) and 0xFFFF
        return IndexedResolution(baseAddress, address, read(address))
    }

    fun zeroPageIndexed(x: Boolean): IndexedResolution {
        val baseAddress = operand8()
        val index = if (x) cpu.registers.indexX.toUnsignedInt() else cpu.registers.indexY.toUnsignedInt()
        val address = (baseAddress + index) and 0xFF
        return IndexedResolution(baseAddress, address, read(address))
    }

    fun jumpIndirectTarget(): Int {
        val pointer = operand16()
        val low = read(pointer).toUnsignedInt()
        val highAddress = (pointer and 0xFF00) or ((pointer + 1) and 0xFF)
        val high = read(highAddress).toUnsignedInt()
        return low or (high shl 8)
    }

    private fun operand8(): Int = read(cpu.registers.programCounter.toUnsignedInt()).toUnsignedInt()

    private fun operand16(): Int {
        val pc = cpu.registers.programCounter.toUnsignedInt()
        return read(pc).toUnsignedInt() or (read(pc + 1).toUnsignedInt() shl 8)
    }

    private fun zeroPageWord(pointer: Int): Int =
        read(pointer).toUnsignedInt() or (read((pointer + 1) and 0xFF).toUnsignedInt() shl 8)

    private fun read(address: Int): Byte = cpu.memory.peek(address and 0xFFFF)
}
