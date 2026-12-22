package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class VramAddress {

    var coarseXScroll = 0
    var coarseYScroll = 0
    var horizontalNameTable = false
    var verticalNameTable = false
    var fineYScroll = 0

    fun setUpper7Bits(bits: Byte) {
        fineYScroll = (bits.toUnsignedInt() shr 4) and 0x03
        horizontalNameTable = bits.isBitSet(2)
        verticalNameTable = bits.isBitSet(3)
        coarseYScroll = (coarseYScroll and 0x07) or ((bits.toUnsignedInt() and 0x03) shl 3)
    }

    fun setLowerByte(byte: Byte) {
        coarseXScroll = byte.toUnsignedInt() and 0x1F
        coarseYScroll = (coarseYScroll and 0x18) or ((byte.toUnsignedInt()) shr 5)
    }

    fun setFrom(other: VramAddress) {
        coarseXScroll = other.coarseXScroll
        coarseYScroll = other.coarseYScroll
        horizontalNameTable = other.horizontalNameTable
        verticalNameTable = other.verticalNameTable
        fineYScroll = other.fineYScroll
    }

    fun updateNameTable(nameTable: Int) {
        val byte = nameTable.toSignedByte()
        horizontalNameTable = byte.isBitSet(0)
        verticalNameTable = byte.isBitSet(1)
    }

    private fun getNameTable() = (if (verticalNameTable) 2 else 0) + (if (horizontalNameTable) 1 else 0)

    fun getNameTableNum() = getNameTable()

    fun incrementVerticalPosition() {
        fineYScroll++

        if (fineYScroll > 7) {
            fineYScroll = 0

            when (coarseYScroll) {
                29 -> {
                    coarseYScroll = 0
                    verticalNameTable = !verticalNameTable
                }
                31 -> {
                    coarseYScroll = 0
                }
                else -> {
                    coarseYScroll++
                }
            }
        }
    }

    fun incrementHorizontalPosition() {
        coarseXScroll++

        if (coarseXScroll > 31) {
            horizontalNameTable = !horizontalNameTable
            coarseXScroll = 0
        }
    }

    fun increment(amount: Int) {
        var addr = asAddress()
        addr = (addr + amount) and 0x3FFF

        coarseXScroll = addr and 0x1F
        coarseYScroll = (addr shr 5) and 0x1F
        horizontalNameTable = (addr shr 10).isBitSet(0)
        verticalNameTable = (addr shr 10).isBitSet(1)
        fineYScroll = (addr shr 12) and 0x07
    }

    internal fun setAddress(address: Int) {
        coarseXScroll = address and 0x1F
        coarseYScroll = (address shr 5) and 0x1F
        horizontalNameTable = (address and 0x400) != 0
        verticalNameTable = (address and 0x800) != 0
        fineYScroll = (address shr 12) and 0x07
    }

    infix operator fun plusAssign(vramAddressIncrement: Int) {
        increment(vramAddressIncrement)
    }

    fun asAddress() = (((((fineYScroll shl 2) or getNameTable()) shl 5) or coarseYScroll) shl 5) or coarseXScroll

    fun saveState(out: DataOutput) {
        out.writeInt(coarseXScroll)
        out.writeInt(coarseYScroll)
        out.writeBoolean(horizontalNameTable)
        out.writeBoolean(verticalNameTable)
        out.writeInt(fineYScroll)
    }

    fun loadState(input: DataInput) {
        coarseXScroll = input.readInt()
        coarseYScroll = input.readInt()
        horizontalNameTable = input.readBoolean()
        verticalNameTable = input.readBoolean()
        fineYScroll = input.readInt()
    }
}
