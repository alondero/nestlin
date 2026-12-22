package com.github.alondero.nestlin.gamepak

import java.io.DataInput
import java.io.DataOutput

interface ChrMemory {
    fun read(offset: Int): Byte
    fun write(offset: Int, value: Byte)

    fun peek(offset: Int): Byte = read(offset)

    fun serialize(out: DataOutput) {}

    fun deserialize(input: DataInput) {}

    fun snapshotBytes(): ByteArray? = null

    val backing: ByteArray? get() = null

    companion object {
        fun default(chrRom: ByteArray, chrRamSize: Int = 0x2000): ChrMemory =
            DefaultChrMemory(chrRom, chrRamSize)
    }
}

class DefaultChrMemory(
    chrRom: ByteArray,
    chrRamSize: Int = 0x2000
) : ChrMemory {
    private val ram: ByteArray =
        if (chrRom.isEmpty()) ByteArray(chrRamSize) else ByteArray(0)
    private val rom: ByteArray = chrRom

    override val backing: ByteArray get() = if (ram.isNotEmpty()) ram else rom

    override fun read(offset: Int): Byte {
        val storage = if (ram.isNotEmpty()) ram else rom
        if (offset < 0 || offset >= storage.size) {
            throw IndexOutOfBoundsException("Index $offset out of bounds for length ${storage.size}")
        }
        return storage[offset]
    }

    override fun write(offset: Int, value: Byte) {
        if (ram.isEmpty()) return
        if (offset < 0 || offset >= ram.size) {
            throw IndexOutOfBoundsException("Index $offset out of bounds for length ${ram.size}")
        }
        ram[offset] = value
    }

    override fun serialize(out: DataOutput) {
        if (ram.isNotEmpty()) out.write(ram)
    }

    override fun deserialize(input: DataInput) {
        if (ram.isNotEmpty()) input.readFully(ram)
    }

    override fun snapshotBytes(): ByteArray? =
        if (ram.isNotEmpty()) ByteArray(ram.size) { i -> peek(i) } else null
}
