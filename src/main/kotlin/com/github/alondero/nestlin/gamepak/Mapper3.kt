package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper3(private val gamePak: GamePak) : Mapper {

    data class Write(val address: Int, val value: Int)

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)
    private var chrBank = 0

    var writeTrace: MutableList<Write>? = null

    private fun applyBusConflict(address: Int, value: Byte): Int {
        val romByte = programRom[(address - 0x8000) % programRom.size].toUnsignedInt()
        return value.toUnsignedInt() and romByte
    }

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0
        return programRom[(address - 0x8000) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x8000..0xFFFF) {
            writeTrace?.add(Write(address, value.toUnsignedInt()))
            val effective = applyBusConflict(address, value)
            chrBank = effective and 0x03
        }
    }

    override fun snapshot(): MapperStateSnapshot = MapperStateSnapshot(
        mapperId = 3,
        type = "CNROM",
        banks = mapOf("chr" to chrBank),
        registers = emptyMap(),
        irqState = null,
        chrRam = chrMemory.snapshotBytes()
    )

    override fun bankWindows(): BankWindows? = windows

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int = (slot * 0x2000) % programRom.size
        override fun chrOffset(page: Int): Int = if (chrRom.isEmpty()) page * 0x400 else (chrBank * 0x2000 + page * 0x400) % chrRom.size
    }

    override fun ppuRead(address: Int): Byte {
        return if (chrRom.isEmpty()) {
            chrMemory.read(address and 0x1FFF)
        } else {
            chrRom[(chrBank * 0x2000 + (address and 0x1FFF)) % chrRom.size]
        }
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) {
            chrMemory.write(address and 0x1FFF, value)
        }
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return when (gamePak.header.mirroring) {
            Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
            Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
        }
    }

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(chrBank)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        chrBank = input.readInt()
        chrMemory.deserialize(input)
    }
}
