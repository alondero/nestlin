package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper2(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)
    private val prgBankCount = programRom.size / 0x4000
    private var chrBank = 0
    private var prgBank = (prgBankCount - 1).coerceAtLeast(1)

    private fun prgByte(bankIndex: Int, windowBase: Int, address: Int): Byte {
        return programRom[((bankIndex * 0x4000) + (address - windowBase)) % programRom.size]
    }

    private fun applyBusConflict(address: Int, value: Byte): Int {
        val (bankIndex, windowBase) = if (address < 0xC000) {
            prgBank to 0x8000
        } else {
            (prgBankCount - 1) to 0xC000
        }
        val romByte = prgByte(bankIndex, windowBase, address).toUnsignedInt()
        return value.toUnsignedInt() and romByte
    }

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0
        return if (address < 0xC000) {
            prgByte(prgBank, 0x8000, address)
        } else {
            prgByte(prgBankCount - 1, 0xC000, address)
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x8000..0xFFFF) {
            val v = applyBusConflict(address, value)
            prgBank = v
            chrBank = (v shr 3) and 0x03
        }
    }

    override fun bankWindows(): BankWindows? = windows

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int = ((if (slot < 2) prgBank else prgBankCount - 1) * 0x4000 + (slot and 1) * 0x2000) % programRom.size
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

    override fun snapshot(): MapperStateSnapshot = MapperStateSnapshot(
        mapperId = 2,
        type = "UxROM",
        banks = mapOf("prgBank" to prgBank, "chrBank" to chrBank),
        registers = emptyMap(),
        irqState = null,
        chrRam = chrMemory.snapshotBytes()
    )

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank)
        out.writeInt(chrBank)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank = input.readInt()
        chrBank = input.readInt()
        chrMemory.deserialize(input)
    }
}
