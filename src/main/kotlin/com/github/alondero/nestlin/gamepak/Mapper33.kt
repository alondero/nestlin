package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper33(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom

    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prgBankCount = (programRom.size / 0x2000).coerceAtLeast(1)

    private var prgBank0 = 0
    private var prgBank1 = 0

    private val chrBanks = IntArray(8) { 0 }

    private var horizontalMirroring: Boolean = gamePak.header.mirroring == Header.Mirroring.HORIZONTAL

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0
        return when (address and 0xE000) {
            0x8000 -> programRom[(prgBank0 * 0x2000 + (address - 0x8000)) % programRom.size]
            0xA000 -> programRom[(prgBank1 * 0x2000 + (address - 0xA000)) % programRom.size]
            0xC000 -> {
                val bank = (prgBankCount - 2).coerceAtLeast(0)
                programRom[(bank * 0x2000 + (address - 0xC000)) % programRom.size]
            }
            else -> {
                val bank = (prgBankCount - 1).coerceAtLeast(0)
                programRom[(bank * 0x2000 + (address - 0xE000)) % programRom.size]
            }
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address < 0x8000) return
        val v = value.toUnsignedInt()
        when (address and 0xA003) {
            0x8000 -> {
                prgBank0 = v and 0x3F
                horizontalMirroring = (v and 0x40) != 0
            }
            0x8001 -> prgBank1 = v and 0x3F
            0x8002 -> {
                chrBanks[0] = v * 2
                chrBanks[1] = v * 2 + 1
            }
            0x8003 -> {
                chrBanks[2] = v * 2
                chrBanks[3] = v * 2 + 1
            }
            0xA000, 0xA001, 0xA002, 0xA003 -> chrBanks[4 + (address and 0x03)] = v
        }
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) {
            return chrMemory.read(a)
        }
        val bankIndex = chrBanks[a ushr 10]
        val offsetInBank = a and 0x03FF
        return chrRom[(bankIndex * 0x0400 + offsetInBank) % chrRom.size]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) chrMemory.write(address and 0x1FFF, value)
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return if (horizontalMirroring) Mapper.MirroringMode.HORIZONTAL
        else Mapper.MirroringMode.VERTICAL
    }

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank0)
        out.writeInt(prgBank1)
        for (b in chrBanks) out.writeInt(b)
        out.writeBoolean(horizontalMirroring)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank0 = input.readInt()
        prgBank1 = input.readInt()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        horizontalMirroring = input.readBoolean()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 33,
            type = "Taito TC0190",
            banks = mapOf(
                "prgBank0" to prgBank0,
                "prgBank1" to prgBank1,
                "chrBank0" to chrBanks[0],
                "chrBank1" to chrBanks[1],
                "chrBank2" to chrBanks[2],
                "chrBank3" to chrBanks[3],
                "chrBank4" to chrBanks[4],
                "chrBank5" to chrBanks[5],
                "chrBank6" to chrBanks[6],
                "chrBank7" to chrBanks[7]
            ),
            registers = mapOf(
                "horizontalMirroring" to if (horizontalMirroring) 1 else 0
            ),
            irqState = null,
            chrRam = chrMemory.snapshotBytes()
        )
    }
}
