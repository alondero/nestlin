package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.apu.ExpansionAudioChannel
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper19(private val gamePak: GamePak) : Mapper {

    private val programRom: ByteArray = gamePak.programRom
    private val chrRom: ByteArray = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom, chrRamSize = 0x3000)

    private val extendedChrRam: ByteArray = ByteArray(0x1000)

    private val prgRam = ByteArray(0x2000)
    private var prgRamGlobalWriteEnable = false
    private var prgRamPageWriteProtectMask = 0
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    private var prgBank0 = 0
    private var prgBank1 = 0
    private var prgBank2 = 0

    private val chrBanks = IntArray(12)

    private var lowChrNtMode = false
    private var highChrNtMode = false

    private var irqCounter = 0
    private var irqPending = false

    val audio = Namco163Audio()

    override fun expansionAudioChannels(): List<ExpansionAudioChannel> = listOf(audio)

    override var dataBus: Byte = 0


    override fun cpuRead(address: Int): Byte {
        return when (address) {
            in 0x4800..0x4FFF -> audio.readDataPort()
            in 0x5000..0x57FF -> (irqCounter and 0x00FF).toByte()
            in 0x5800..0x5FFF -> ((irqCounter ushr 8) and 0xFF).toByte()
            in 0x6000..0x7FFF -> prgRam[address - 0x6000]
            in 0x8000..0x9FFF -> {
                val bank = (prgBank0 and 0x3F) % prgBank8Count
                programRom[bank * 0x2000 + (address - 0x8000)]
            }
            in 0xA000..0xBFFF -> {
                val bank = (prgBank1 and 0x3F) % prgBank8Count
                programRom[bank * 0x2000 + (address - 0xA000)]
            }
            in 0xC000..0xDFFF -> {
                val bank = (prgBank2 and 0x3F) % prgBank8Count
                programRom[bank * 0x2000 + (address - 0xC000)]
            }
            in 0xE000..0xFFFF -> {
                val bank = (prgBank8Count - 1).coerceAtLeast(0)
                programRom[bank * 0x2000 + (address - 0xE000)]
            }
            else -> dataBus
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val v = value.toUnsignedInt()
        when {
            address in 0x4800..0x4FFF -> audio.writeDataPort(value)
            address in 0x5000..0x57FF -> {
                irqCounter = (irqCounter and 0xFF00) or v
                irqPending = false
            }
            address in 0x5800..0x5FFF -> {
                irqCounter = (irqCounter and 0x00FF) or (v shl 8)
                irqPending = false
            }
            address in 0x6000..0x7FFF -> {
                val pageIndex = (address - 0x6000) ushr 11
                val protectedByMask = (prgRamPageWriteProtectMask shr pageIndex) and 0x01 != 0
                if (prgRamGlobalWriteEnable && !protectedByMask) {
                    prgRam[address - 0x6000] = value
                    batteryDirty = true
                }
            }
            address < 0x8000 -> Unit
            else -> writeRegister(address, v)
        }
    }

    private fun writeRegister(address: Int, v: Int) {
        when {
            address in 0x8000..0x9FFF -> {
                val idx = (address - 0x8000) ushr 11
                writeChrBankRegister(idx, v, allowNametableExtend = !lowChrNtMode)
            }
            address in 0xA000..0xBFFF -> {
                val idx = ((address - 0xA000) ushr 11) + 4
                writeChrBankRegister(idx, v, allowNametableExtend = !highChrNtMode)
            }
            address in 0xC000..0xC7FF -> {
                writeExtendedChrBank(8, v)
            }
            address in 0xC800..0xCFFF -> writeExtendedChrBank(9, v)
            address in 0xD000..0xD7FF -> writeExtendedChrBank(10, v)
            address in 0xD800..0xDFFF -> writeExtendedChrBank(11, v)
            address in 0xE000..0xE7FF -> {
                prgBank0 = v and 0x3F
                audio.writeSoundEnable(v)
            }
            address in 0xE800..0xEFFF -> {
                prgBank1 = v and 0x3F
                lowChrNtMode = (v and 0x40) != 0
                highChrNtMode = (v and 0x80) != 0
            }
            address in 0xF000..0xF7FF -> prgBank2 = v and 0x3F
            address in 0xF800..0xFFFF -> {
                audio.writeAddressPort(v)
                prgRamGlobalWriteEnable = (v and 0x40) != 0
                prgRamPageWriteProtectMask = v and 0x0F
            }
        }
    }

    private fun writeChrBankRegister(idx: Int, v: Int, allowNametableExtend: Boolean) {
        chrBanks[idx] = if (allowNametableExtend && v >= 0xE0) {
            0x100 or (v and 0x01)
        } else {
            v and 0xFF
        }
    }

    private fun writeExtendedChrBank(idx: Int, v: Int) {
        chrBanks[idx] = if (v >= 0xE0) 0x100 or (v and 0x01) else v and 0xFF
    }

    private val prgBank8Count = (programRom.size / 0x2000).coerceAtLeast(1)


    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        val bankIndex = a ushr 10
        val bank = chrBanks[bankIndex]
        if (bank and 0x100 != 0) {
            val ntOffset = (bank and 0x01) * 0x400
            return extendedChrRam[ntOffset + (a and 0x03FF)]
        }
        val rom = chrRom
        return if (rom.isNotEmpty()) {
            val offset = (bank and 0xFF) * 0x0400 + (a and 0x03FF)
            rom[offset % rom.size]
        } else {
            chrMemory.read(bankIndex * 0x0400 + (a and 0x03FF))
        }
    }

    override fun ppuWrite(address: Int, value: Byte) {
        val a = address and 0x1FFF
        val bankIndex = a ushr 10
        val bank = chrBanks[bankIndex]
        if (bank and 0x100 != 0) {
            val ntOffset = (bank and 0x01) * 0x400
            extendedChrRam[ntOffset + (a and 0x03FF)] = value
            return
        }
        if (chrRom.isEmpty()) {
            chrMemory.write(bankIndex * 0x0400 + (a and 0x03FF), value)
        }
    }

    override fun readNametableOverride(address: Int): Byte? {
        val a = address - 0x2000
        if (a < 0 || a >= 0x1000) return null
        val bankIndex = 8 + (a ushr 10)
        val bank = chrBanks[bankIndex]
        if (bank and 0x100 == 0) return null
        val ntOffset = (bank and 0x01) * 0x400
        return extendedChrRam[ntOffset + (a and 0x03FF)]
    }

    override fun writeNametableOverride(address: Int, value: Byte): Boolean {
        val a = address - 0x2000
        if (a < 0 || a >= 0x1000) return false
        val bankIndex = 8 + (a ushr 10)
        val bank = chrBanks[bankIndex]
        if (bank and 0x100 == 0) return false
        val ntOffset = (bank and 0x01) * 0x400
        extendedChrRam[ntOffset + (a and 0x03FF)] = value
        return true
    }


    override fun currentMirroring(): Mapper.MirroringMode {
        return when (gamePak.header.mirroring) {
            Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
            Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
        }
    }


    override fun tickCpuCycle() {
        audio.tick(1)
        if ((irqCounter and 0x8000) != 0 && (irqCounter and 0x7FFF) != 0x7FFF) {
            irqCounter++
            if ((irqCounter and 0x7FFF) == 0x7FFF) {
                irqPending = true
            }
        }
    }

    override fun isIrqPending(): Boolean = irqPending
    override fun acknowledgeIrq() {
    }


    override fun snapshot(): MapperStateSnapshot {
        val banks = mutableMapOf(
            "prgBank0" to prgBank0,
            "prgBank1" to prgBank1,
            "prgBank2" to prgBank2
        )
        for (i in 0 until 12) banks["chrBank$i"] = chrBanks[i]
        val baseChrRam = chrMemory.snapshotBytes()
        val combined = if (baseChrRam != null) baseChrRam + extendedChrRam else null
        return MapperStateSnapshot(
            mapperId = 19,
            type = "Namco 163",
            banks = banks,
            registers = mapOf(
                "lowChrNtMode" to if (lowChrNtMode) 1 else 0,
                "highChrNtMode" to if (highChrNtMode) 1 else 0,
                "prgRamGlobalWriteEnable" to if (prgRamGlobalWriteEnable) 1 else 0,
                "prgRamPageWriteProtectMask" to prgRamPageWriteProtectMask
            ),
            irqState = mapOf(
                "irqCounter" to irqCounter,
                "irqPending" to if (irqPending) 1 else 0
            ),
            chrRam = combined,
            prgRam = prgRam.copyOf()
        )
    }


    override val saveStateVersion: Int = 4

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank0)
        out.writeInt(prgBank1)
        out.writeInt(prgBank2)
        for (b in chrBanks) out.writeInt(b)
        out.writeBoolean(lowChrNtMode)
        out.writeBoolean(highChrNtMode)
        out.writeInt(irqCounter)
        out.writeBoolean(irqPending)
        out.writeBoolean(prgRamGlobalWriteEnable)
        out.writeInt(prgRamPageWriteProtectMask)
        out.write(prgRam)
        chrMemory.serialize(out)
        out.write(extendedChrRam)
        audio.saveState(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank0 = input.readInt()
        prgBank1 = input.readInt()
        prgBank2 = input.readInt()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        lowChrNtMode = input.readBoolean()
        highChrNtMode = input.readBoolean()
        irqCounter = input.readInt()
        irqPending = input.readBoolean()
        prgRamGlobalWriteEnable = input.readBoolean()
        prgRamPageWriteProtectMask = input.readInt()
        input.readFully(prgRam)
        chrMemory.deserialize(input)
        input.readFully(extendedChrRam)
        audio.loadState(input)
    }
}
