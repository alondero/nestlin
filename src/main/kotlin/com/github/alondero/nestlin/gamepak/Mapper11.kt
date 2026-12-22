package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper11(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)
    private var chrBank = 0
    private var prgBank = 0

    private fun applyBusConflict(address: Int, value: Byte): Int {
        val romByte = programRom[(prgBank * 0x8000 + (address - 0x8000)) % programRom.size].toUnsignedInt()
        return value.toUnsignedInt() and romByte
    }

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0
        return programRom[(prgBank * 0x8000 + (address - 0x8000)) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x8000..0xFFFF) {
            val valueInt = applyBusConflict(address, value)
            chrBank = (valueInt shr 4) and 0x0F
            prgBank = valueInt and 0x03
        }
    }

    override fun bankWindows(): BankWindows? = windows

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int = (prgBank * 0x8000 + slot * 0x2000) % programRom.size
        override fun chrOffset(page: Int): Int = if (chrRom.isEmpty()) page * 0x400 else (chrBank * 0x2000 + page * 0x400) % chrRom.size
    }

    override fun ppuRead(address: Int): Byte {
        val maskedAddress = address and 0x1FFF
        return if (chrRom.isEmpty()) {
            chrMemory.read(maskedAddress)
        } else {
            chrRom[(chrBank * 0x2000 + maskedAddress) % chrRom.size]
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
        out.writeInt(prgBank)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        chrBank = input.readInt()
        prgBank = input.readInt()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 11,
            type = "Color Dreams",
            banks = mapOf("chrBank" to chrBank),
            registers = emptyMap(),
            irqState = null,
            chrRam = chrMemory.snapshotBytes()
        )
    }
}
