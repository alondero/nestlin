package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper228(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom

    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private var prgBank0 = 0
    private var prgBank1 = 0

    private var prgOpenBus = false

    private var chrBank = 0

    private var horizontalMirroring = false

    override var dataBus: Byte = 0

    init {
        cpuWrite(0x8000, 0)
    }

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return dataBus
        if (prgOpenBus) return dataBus
        return if (address and 0x4000 == 0) {
            programRom[(prgBank0 * 0x4000 + (address - 0x8000)) % programRom.size]
        } else {
            programRom[(prgBank1 * 0x4000 + (address - 0xC000)) % programRom.size]
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address < 0x8000) return

        val rawChip = (address ushr 11) and 0x03
        prgOpenBus = (rawChip == 2)
        val chipForIndex = if (rawChip == 3) 2 else rawChip
        val prgPage = ((address ushr 6) and 0x1F) or (chipForIndex shl 5)

        if (address and 0x20 != 0) {
            prgBank0 = prgPage
            prgBank1 = prgPage
        } else {
            prgBank0 = prgPage and 0xFE
            prgBank1 = (prgPage and 0xFE) + 1
        }

        chrBank = ((address and 0x0F) shl 2) or (value.toUnsignedInt() and 0x03)

        horizontalMirroring = (address and 0x2000) != 0
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) return chrMemory.read(a)
        return chrRom[(chrBank * 0x2000 + a) % chrRom.size]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) chrMemory.write(address and 0x1FFF, value)
    }

    override fun currentMirroring(): Mapper.MirroringMode =
        if (horizontalMirroring) Mapper.MirroringMode.HORIZONTAL
        else Mapper.MirroringMode.VERTICAL

    override val saveStateVersion: Int = 1

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank0)
        out.writeInt(prgBank1)
        out.writeInt(chrBank)
        out.writeBoolean(prgOpenBus)
        out.writeBoolean(horizontalMirroring)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank0 = input.readInt()
        prgBank1 = input.readInt()
        chrBank = input.readInt()
        prgOpenBus = input.readBoolean()
        horizontalMirroring = input.readBoolean()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot =
        MapperStateSnapshot(
            mapperId = 228,
            type = "Action 52 / Active Enterprises",
            banks = mapOf(
                "prgBank0" to prgBank0,
                "prgBank1" to prgBank1,
                "chrBank" to chrBank
            ),
            registers = mapOf(
                "horizontalMirroring" to if (horizontalMirroring) 1 else 0,
                "prgOpenBus" to if (prgOpenBus) 1 else 0
            ),
            irqState = null,
            chrRam = chrMemory.snapshotBytes()
        )
}
