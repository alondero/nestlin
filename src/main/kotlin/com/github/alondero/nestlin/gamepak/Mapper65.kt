package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper65(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom

    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prgBankCount = (programRom.size / 0x2000).coerceAtLeast(1)

    private val prgBanks = intArrayOf(0, 1, 0xFE)

    private val chrBanks = IntArray(8)

    private var horizontalMirroring: Boolean =
        gamePak.header.mirroring == Header.Mirroring.HORIZONTAL

    private var irqEnabled = false
    private var irqCounter = 0
    private var irqReloadValue = 0
    private var irqPending = false

    override fun tickCpuCycle() {
        if (!irqEnabled) return
        irqCounter--
        if (irqCounter == 0) {
            irqEnabled = false
            irqPending = true
        }
    }

    override fun isIrqPending(): Boolean = irqPending

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0
        return when (address and 0xE000) {
            0x8000 -> programRom[(prgBanks[0] * 0x2000 + (address - 0x8000)) % programRom.size]
            0xA000 -> programRom[(prgBanks[1] * 0x2000 + (address - 0xA000)) % programRom.size]
            0xC000 -> programRom[(prgBanks[2] * 0x2000 + (address - 0xC000)) % programRom.size]
            else -> {
                val lastBank = (prgBankCount - 1).coerceAtLeast(0)
                programRom[(lastBank * 0x2000 + (address - 0xE000)) % programRom.size]
            }
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val v = value.toUnsignedInt()
        when (address and 0xF000) {
            0x8000 -> prgBanks[0] = v
            0x9000 -> when (address and 0x00FF) {
                0x01 -> horizontalMirroring = (v and 0x80) != 0
                0x03 -> {
                    irqEnabled = (v and 0x80) != 0
                    irqPending = false
                }
                0x04 -> {
                    irqCounter = irqReloadValue
                    irqPending = false
                }
                0x05 -> irqReloadValue = (irqReloadValue and 0x00FF) or (v shl 8)
                0x06 -> irqReloadValue = (irqReloadValue and 0xFF00) or v
            }
            0xA000 -> prgBanks[1] = v
            0xB000 -> {
                chrBanks[address and 0x07] = v
            }
            0xC000 -> prgBanks[2] = v
        }
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) return chrMemory.read(a)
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
        for (b in prgBanks) out.writeInt(b)
        for (b in chrBanks) out.writeInt(b)
        out.writeBoolean(horizontalMirroring)
        out.writeBoolean(irqEnabled)
        out.writeInt(irqCounter)
        out.writeInt(irqReloadValue)
        out.writeBoolean(irqPending)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        for (i in prgBanks.indices) prgBanks[i] = input.readInt()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        horizontalMirroring = input.readBoolean()
        irqEnabled = input.readBoolean()
        irqCounter = input.readInt()
        irqReloadValue = input.readInt()
        irqPending = input.readBoolean()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 65,
            type = "Irem H3001",
            banks = mapOf(
                "prgBank0" to prgBanks[0],
                "prgBank1" to prgBanks[1],
                "prgBank2" to prgBanks[2],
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
            irqState = mapOf(
                "irqEnabled" to if (irqEnabled) 1 else 0,
                "irqCounter" to irqCounter,
                "irqReloadValue" to irqReloadValue,
                "irqPending" to if (irqPending) 1 else 0
            ),
            chrRam = chrMemory.snapshotBytes()
        )
    }
}
