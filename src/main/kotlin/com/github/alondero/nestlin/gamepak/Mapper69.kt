package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper69(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prgBankCount = programRom.size / 0x2000

    private var command = 0

    private val chrBanks = IntArray(8)

    private val prgBanks = IntArray(3)

    private var prg6000Bank = 0
    private var prgRamSelected = false
    private var prgRamEnabled = false
    private val prgRam = ByteArray(0x2000)

    private var mirroringMode: Int? = null

    private var irqCounter = 0
    private var irqCounterEnable = false
    private var irqEnable = false
    private var irqPending = false

    override fun tickCpuCycle() {
        if (!irqCounterEnable) return
        if (irqCounter == 0 && irqEnable) irqPending = true
        irqCounter = (irqCounter - 1) and 0xFFFF
    }

    override fun isIrqPending(): Boolean = irqPending

    override fun cpuRead(address: Int): Byte {
        return when {
            address in 0x6000..0x7FFF -> {
                if (prgRamSelected) {
                    if (prgRamEnabled) prgRam[address - 0x6000] else 0
                } else {
                    programRom[(prg6000Bank * 0x2000 + (address - 0x6000)) % programRom.size]
                }
            }
            address in 0x8000..0x9FFF -> programRom[(prgBanks[0] * 0x2000 + (address - 0x8000)) % programRom.size]
            address in 0xA000..0xBFFF -> programRom[(prgBanks[1] * 0x2000 + (address - 0xA000)) % programRom.size]
            address in 0xC000..0xDFFF -> programRom[(prgBanks[2] * 0x2000 + (address - 0xC000)) % programRom.size]
            address in 0xE000..0xFFFF -> programRom[((prgBankCount - 1) * 0x2000 + (address - 0xE000)) % programRom.size]
            else -> 0
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val v = value.toUnsignedInt()
        when {
            address in 0x6000..0x7FFF -> {
                if (prgRamSelected && prgRamEnabled) prgRam[address - 0x6000] = value
            }
            address in 0x8000..0x9FFF -> command = v and 0x0F
            address in 0xA000..0xBFFF -> writeParameter(v)
        }
    }

    private fun writeParameter(v: Int) {
        when (command) {
            in 0..7 -> chrBanks[command] = v
            0x8 -> {
                prg6000Bank = v and 0x3F
                prgRamSelected = (v and 0x40) != 0
                prgRamEnabled = (v and 0x80) != 0
            }
            0x9 -> prgBanks[0] = v and 0x3F
            0xA -> prgBanks[1] = v and 0x3F
            0xB -> prgBanks[2] = v and 0x3F
            0xC -> mirroringMode = v and 0x03
            0xD -> {
                irqCounterEnable = (v and 0x80) != 0
                irqEnable = (v and 0x01) != 0
                irqPending = false
            }
            0xE -> irqCounter = (irqCounter and 0xFF00) or v
            0xF -> irqCounter = (irqCounter and 0x00FF) or (v shl 8)
        }
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) return chrMemory.read(a)
        val bank = chrBanks[a shr 10]
        return chrRom[(bank * 0x0400 + (a and 0x03FF)) % chrRom.size]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) chrMemory.write(address and 0x1FFF, value)
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return when (mirroringMode) {
            0 -> Mapper.MirroringMode.VERTICAL
            1 -> Mapper.MirroringMode.HORIZONTAL
            2 -> Mapper.MirroringMode.ONE_SCREEN_LOWER
            3 -> Mapper.MirroringMode.ONE_SCREEN_UPPER
            else -> when (gamePak.header.mirroring) {
                Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
                Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
            }
        }
    }

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(command)
        for (b in chrBanks) out.writeInt(b)
        for (b in prgBanks) out.writeInt(b)
        out.writeInt(prg6000Bank)
        out.writeBoolean(prgRamSelected)
        out.writeBoolean(prgRamEnabled)
        out.write(prgRam)
        out.writeInt(mirroringMode ?: -1)
        out.writeInt(irqCounter)
        out.writeBoolean(irqCounterEnable)
        out.writeBoolean(irqEnable)
        out.writeBoolean(irqPending)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        command = input.readInt()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        for (i in prgBanks.indices) prgBanks[i] = input.readInt()
        prg6000Bank = input.readInt()
        prgRamSelected = input.readBoolean()
        prgRamEnabled = input.readBoolean()
        input.readFully(prgRam)
        val mirror = input.readInt()
        mirroringMode = if (mirror < 0) null else mirror
        irqCounter = input.readInt()
        irqCounterEnable = input.readBoolean()
        irqEnable = input.readBoolean()
        irqPending = input.readBoolean()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 69,
            type = "Sunsoft FME-7",
            banks = mapOf(
                "prg6000" to prg6000Bank,
                "prg8000" to prgBanks[0],
                "prgA000" to prgBanks[1],
                "prgC000" to prgBanks[2],
                "chr0" to chrBanks[0],
                "chr1" to chrBanks[1],
                "chr2" to chrBanks[2],
                "chr3" to chrBanks[3],
                "chr4" to chrBanks[4],
                "chr5" to chrBanks[5],
                "chr6" to chrBanks[6],
                "chr7" to chrBanks[7]
            ),
            registers = mapOf(
                "command" to command,
                "prgRamSelected" to if (prgRamSelected) 1 else 0,
                "prgRamEnabled" to if (prgRamEnabled) 1 else 0,
                "mirroring" to (mirroringMode ?: -1)
            ),
            irqState = mapOf(
                "irqCounter" to irqCounter,
                "irqCounterEnable" to if (irqCounterEnable) 1 else 0,
                "irqEnable" to if (irqEnable) 1 else 0,
                "irqPending" to if (irqPending) 1 else 0
            ),
            chrRam = chrMemory.snapshotBytes(),
            prgRam = prgRam.copyOf()
        )
    }
}
