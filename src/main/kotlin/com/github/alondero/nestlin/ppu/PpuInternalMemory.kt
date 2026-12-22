package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.readEnum
import java.io.DataInput
import java.io.DataOutput

class PpuInternalMemory {

    fun interface ChrRead { operator fun invoke(address: Int): Byte }
    fun interface ChrWrite { operator fun invoke(address: Int, value: Byte) }
    fun interface NametableRead { operator fun invoke(address: Int): Byte? }
    fun interface NametableWrite { operator fun invoke(address: Int, value: Byte): Boolean }

    private val patternTable0 = ByteArray(0x1000)
    private val patternTable1 = ByteArray(0x1000)
    private val nameTable0 = ByteArray(0x400)
    private val nameTable1 = ByteArray(0x400)
    private val nameTable2 = ByteArray(0x400)
    private val nameTable3 = ByteArray(0x400)
    private val paletteRam = PaletteRam()

    var mirroring = Mirroring.HORIZONTAL

    var chrReadDelegate: ChrRead? = null
    var chrWriteDelegate: ChrWrite? = null

    var nametableReadDelegate: NametableRead? = null
    var nametableWriteDelegate: NametableWrite? = null

    private var lastA12High: Boolean = false
    private var m2CyclesSinceA12Low: Int = 0
    var a12EdgeListener: ((Boolean) -> Unit)? = null

    private fun emitA12(addr: Int) {
        val high = (addr and 0x1000) != 0
        if (high != lastA12High) {
            if (!high) {
                m2CyclesSinceA12Low = 0
            } else {
                if (m2CyclesSinceA12Low >= 3) {
                    a12EdgeListener?.invoke(true)
                }
                m2CyclesSinceA12Low = 0
            }
            lastA12High = high
        }
        if (!high) {
            m2CyclesSinceA12Low++
        }
    }

    internal val a12High: Boolean get() = lastA12High
    internal val paletteVersion: Int get() = paletteRam.version

    internal fun paletteEntry(index: Int): Int = paletteRam[index].toInt() and 0x3F

    internal fun nametableAt(quadrant: Int): ByteArray = nametable(0x2000 or (quadrant shl 10))

    internal fun fetchA12Low(count: Int) {
        if (lastA12High) {
            lastA12High = false
            m2CyclesSinceA12Low = 0
        }
        m2CyclesSinceA12Low += count
    }

    internal fun fetchA12High() {
        if (!lastA12High) {
            if (m2CyclesSinceA12Low >= 3) a12EdgeListener?.invoke(true)
            m2CyclesSinceA12Low = 0
            lastA12High = true
        }
    }

    fun resetA12State() {
        lastA12High = false
        m2CyclesSinceA12Low = 0
    }

    enum class Mirroring {
        HORIZONTAL,
        VERTICAL,
        ONE_SCREEN_LOWER,
        ONE_SCREEN_UPPER,
        FOUR_SCREEN
    }

    private fun nametable(addr: Int): ByteArray {
        val tableIndex = when (mirroring) {
            Mirroring.HORIZONTAL -> {
                (addr ushr 11) and 1
            }
            Mirroring.VERTICAL -> {
                (addr ushr 10) and 1
            }
            Mirroring.ONE_SCREEN_LOWER -> 0
            Mirroring.ONE_SCREEN_UPPER -> 1
            Mirroring.FOUR_SCREEN -> (addr ushr 10) and 3
        }
        return when (tableIndex) {
            0 -> nameTable0
            1 -> nameTable1
            2 -> nameTable2
            else -> nameTable3
        }
    }

    operator fun get(addr: Int): Byte = when (addr) {
        in 0x0000..0x0FFF -> {
            emitA12(addr)
            chrReadDelegate?.invoke(addr) ?: patternTable0[addr]
        }
        in 0x1000..0x1FFF -> {
            emitA12(addr)
            chrReadDelegate?.invoke(addr) ?: patternTable1[addr - 0x1000]
        }
        in 0x2000..0x2FFF -> {
            emitA12(addr)
            nametableReadDelegate?.invoke(addr) ?: run {
                nametable(addr)[addr and 0x3FF]
            }
        }
        in 0x3000..0x3EFF -> this[addr - 0x1000]
        else  -> paletteRam[addr % 0x020]
    }

    operator fun set(addr: Int, value: Byte) {
        when (addr) {
            in 0x0000..0x0FFF -> {
                emitA12(addr)
                chrWriteDelegate?.invoke(addr, value) ?: Unit
            }
            in 0x1000..0x1FFF -> {
                emitA12(addr)
                chrWriteDelegate?.invoke(addr, value) ?: Unit
            }
            in 0x2000..0x2FFF -> {
                emitA12(addr)
                if (nametableWriteDelegate?.invoke(addr, value) != true) {
                    nametable(addr)[addr and 0x3FF] = value
                }
            }
            in 0x3000..0x3EFF -> this[addr - 0x1000] = value
            else  -> paletteRam[addr % 0x020] = value
        }
    }

    fun loadChrRom(chrRom: ByteArray) {
        if (chrRom.isEmpty()) return

        val table0Size = minOf(0x1000, chrRom.size)
        chrRom.copyInto(
            destination = patternTable0,
            destinationOffset = 0,
            startIndex = 0,
            endIndex = table0Size
        )


        if (chrRom.size < 0x2000) {
            patternTable0.copyInto(patternTable1)
        } else {
            val table1Size = minOf(0x1000, chrRom.size - 0x1000)
            chrRom.copyInto(
                destination = patternTable1,
                destinationOffset = 0,
                startIndex = 0x1000,
                endIndex = 0x1000 + table1Size
            )
        }
    }

    fun saveState(out: DataOutput) {
        out.write(patternTable0)
        out.write(patternTable1)
        out.write(nameTable0)
        out.write(nameTable1)
        paletteRam.saveState(out)
        out.writeInt(mirroring.ordinal)
        if (mirroring == Mirroring.FOUR_SCREEN) {
            out.write(nameTable2)
            out.write(nameTable3)
        }
        out.writeBoolean(lastA12High)
        out.writeInt(m2CyclesSinceA12Low)
    }

    fun loadState(input: DataInput) {
        input.readFully(patternTable0)
        input.readFully(patternTable1)
        input.readFully(nameTable0)
        input.readFully(nameTable1)
        paletteRam.loadState(input)
        mirroring = input.readEnum<Mirroring>()
        if (mirroring == Mirroring.FOUR_SCREEN) {
            input.readFully(nameTable2)
            input.readFully(nameTable3)
        }
        lastA12High = input.readBoolean()
        m2CyclesSinceA12Low = input.readInt()
    }
}

class PaletteRam {
    internal var version = 0
        private set

    private val memory = byteArrayOf(
        0x09, 0x01, 0x00, 0x01, 0x00, 0x02, 0x02, 0x0D,
        0x08, 0x10, 0x08, 0x24, 0x00, 0x00, 0x04, 0x2C,
        0x09, 0x01, 0x34, 0x03, 0x00, 0x04, 0x00, 0x14,
        0x08, 0x3A, 0x00, 0x02, 0x00, 0x20, 0x2C, 0x08
    )

    operator fun get(addr: Int): Byte {
        val index = addr and 0x1F
        val mirroredIndex = if (index and 0x13 == 0x10) index and 0x0F else index
        return memory[mirroredIndex]
    }

    operator fun set(addr: Int, value: Byte) {
        val index = addr and 0x1F
        val mirroredIndex = if (index and 0x13 == 0x10) index and 0x0F else index
        memory[mirroredIndex] = (value.toInt() and 0x3F).toByte()
        version++
    }

    fun saveState(out: DataOutput) { out.write(memory) }
    fun loadState(input: DataInput) {
        input.readFully(memory)
        version++
    }
}
