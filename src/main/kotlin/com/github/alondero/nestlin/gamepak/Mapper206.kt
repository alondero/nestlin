package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper206(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prgBankCount = programRom.size / 0x2000

    private var prgBank6 = 0
    private var prgBankA = 1

    private val chrBanks = IntArray(6) { 0 }

    private val prgRam = ByteArray(0x2000)
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    private var bankSelect = 0

    override fun cpuRead(address: Int): Byte {
        if (address in 0x6000..0x7FFF) {
            return prgRam[address - 0x6000]
        }
        if (address < 0x8000) return 0

        return when (address and 0xE000) {
            0x8000 -> programRom[(prgBank6 * 0x2000 + (address - 0x8000)) % programRom.size]
            0xA000 -> programRom[(prgBankA * 0x2000 + (address - 0xA000)) % programRom.size]
            0xC000 -> {
                val bank = (prgBankCount - 2).coerceAtLeast(0)
                programRom[(bank * 0x2000 + (address - 0xC000)) % programRom.size]
            }
            0xE000 -> {
                val bank = (prgBankCount - 1).coerceAtLeast(0)
                programRom[(bank * 0x2000 + (address - 0xE000)) % programRom.size]
            }
            else -> 0
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x6000..0x7FFF) {
            prgRam[address - 0x6000] = value
            batteryDirty = true
            return
        }
        if (address < 0x8000) return

        val valueInt = value.toUnsignedInt()
        when (address and 0x8001) {
            0x8000 -> {
                bankSelect = valueInt and 0x07
            }
            0x8001 -> {
                setBank(bankSelect, valueInt)
            }
        }
    }

    private fun setBank(bankIndex: Int, value: Int) {
        when (bankIndex) {
            0, 1 -> chrBanks[bankIndex] = value
            in 2..5 -> chrBanks[bankIndex] = value
            6 -> prgBank6 = value and 0x3F
            7 -> prgBankA = value and 0x3F
        }
    }

    override fun bankWindows(): BankWindows? = windows

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int {
            val bank = when (slot) {
                0 -> prgBank6
                1 -> prgBankA
                2 -> (prgBankCount - 2).coerceAtLeast(0)
                else -> (prgBankCount - 1).coerceAtLeast(0)
            }
            return (bank * 0x2000) % programRom.size
        }
        override fun chrOffset(page: Int): Int {
            if (chrRom.isEmpty()) return page * 0x400
            val bank = if (page < 4) (chrBanks[page shr 1] and 0xFE) + (page and 1) else chrBanks[page - 2]
            return (bank * 0x400) % chrRom.size
        }
    }

    override fun ppuRead(address: Int): Byte {
        val maskedAddress = address and 0x1FFF

        if (chrRom.isEmpty()) {
            return chrMemory.read(maskedAddress)
        }

        return when {
            maskedAddress < 0x0800 -> chrRom[((chrBanks[0] and 0xFE) * 0x0400 + maskedAddress) % chrRom.size]
            maskedAddress < 0x1000 -> chrRom[((chrBanks[1] and 0xFE) * 0x0400 + (maskedAddress - 0x0800)) % chrRom.size]
            maskedAddress < 0x1400 -> chrRom[(chrBanks[2] * 0x0400 + (maskedAddress - 0x1000)) % chrRom.size]
            maskedAddress < 0x1800 -> chrRom[(chrBanks[3] * 0x0400 + (maskedAddress - 0x1400)) % chrRom.size]
            maskedAddress < 0x1C00 -> chrRom[(chrBanks[4] * 0x0400 + (maskedAddress - 0x1800)) % chrRom.size]
            maskedAddress < 0x2000 -> chrRom[(chrBanks[5] * 0x0400 + (maskedAddress - 0x1C00)) % chrRom.size]
            else -> chrRom[maskedAddress % chrRom.size]
        }
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) {
            chrMemory.write(address and 0x1FFF, value)
        }
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        if (gamePak.header.fourScreen) return Mapper.MirroringMode.FOUR_SCREEN
        return when (gamePak.header.mirroring) {
            Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
            Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
        }
    }

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank6)
        out.writeInt(prgBankA)
        for (b in chrBanks) out.writeInt(b)
        out.writeInt(bankSelect)
        out.write(prgRam)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank6 = input.readInt()
        prgBankA = input.readInt()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        bankSelect = input.readInt()
        input.readFully(prgRam)
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 206,
            type = "DxROM / Namcot 108",
            banks = mapOf(
                "prgBank6" to prgBank6,
                "prgBankA" to prgBankA,
                "chrBankR0" to chrBanks[0],
                "chrBankR1" to chrBanks[1],
                "chrBankR2" to chrBanks[2],
                "chrBankR3" to chrBanks[3],
                "chrBankR4" to chrBanks[4],
                "chrBankR5" to chrBanks[5]
            ),
            registers = mapOf(
                "bankSelect" to bankSelect
            ),
            irqState = null,
            chrRam = chrMemory.snapshotBytes(),
            prgRam = prgRam.copyOf()
        )
    }
}
