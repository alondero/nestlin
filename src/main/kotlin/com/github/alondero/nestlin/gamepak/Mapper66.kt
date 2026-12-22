package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper66(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)
    private var prgBank = 0
    private var chrBank = 0

    private val prgBankCount = (programRom.size / 0x8000).coerceAtLeast(1)

    private fun applyBusConflict(address: Int, value: Byte): Int {
        val bankOffset = (prgBank % prgBankCount) * 0x8000
        val romByte = programRom[(bankOffset + (address - 0x8000)) % programRom.size].toUnsignedInt()
        return value.toUnsignedInt() and romByte
    }

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0
        val bankOffset = (prgBank % prgBankCount) * 0x8000
        return programRom[(bankOffset + (address - 0x8000)) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x8000..0xFFFF) {
            val v = applyBusConflict(address, value)
            prgBank = (v shr 4) and 0x03
            chrBank = v and 0x03
        }
    }

    override fun bankWindows(): BankWindows? = windows

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int = ((prgBank % prgBankCount) * 0x8000 + slot * 0x2000) % programRom.size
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
        mapperId = 66,
        type = "GxROM",
        banks = mapOf("prg" to prgBank, "chr" to chrBank),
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
