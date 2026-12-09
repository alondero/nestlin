package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper113(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prgBankCount = (programRom.size / 0x8000).coerceAtLeast(1)

    private var prgBank = prgBankCount - 1
    private var chrBank = 0

    private var verticalMirroring: Boolean =
        gamePak.header.mirroring == Header.Mirroring.VERTICAL

    override var dataBus: Byte = 0

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return dataBus
        val bankOffset = prgBank * 0x8000
        val offset = address - 0x8000
        return programRom[(bankOffset + offset) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if ((address and 0xE100) != 0x4100) return
        val v = value.toUnsignedInt()
        prgBank = (v ushr 3) and 0x07
        chrBank = ((v ushr 3) and 0x08) or (v and 0x07)
        verticalMirroring = (v and 0x80) != 0
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) return chrMemory.read(a)
        return chrRom[(chrBank * 0x2000 + a) % chrRom.size]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) chrMemory.write(address and 0x1FFF, value)
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return if (verticalMirroring) Mapper.MirroringMode.VERTICAL
        else Mapper.MirroringMode.HORIZONTAL
    }

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank)
        out.writeInt(chrBank)
        out.writeBoolean(verticalMirroring)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank = input.readInt()
        chrBank = input.readInt()
        verticalMirroring = input.readBoolean()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 113,
            type = "HES NTD-8 / PT-554A",
            banks = mapOf(
                "prgBank" to prgBank,
                "chrBank" to chrBank
            ),
            registers = mapOf(
                "verticalMirroring" to if (verticalMirroring) 1 else 0
            ),
            irqState = null,
            chrRam = chrMemory.snapshotBytes()
        )
    }
}
