package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper16(private val gamePak: GamePak, private val submapper: Int = 0) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val prgBankCount = programRom.size / 0x4000
    private val chrMask = if (chrRom.isEmpty()) 0 else chrRom.size - 1

    private val regs = IntArray(14)

    private var irqCounter = 0
    private var irqEnable = false
    private var irqPending = false

    private val eeprom: BandaiEeprom? = if (submapper == 5) BandaiEeprom() else null

    private val directIrqWrites = (submapper == 4)

    override fun tickCpuCycle() {
        if (!irqEnable) return
        if (irqCounter == 0) irqPending = true
        irqCounter = (irqCounter - 1) and 0xFFFF
    }

    override fun isIrqPending(): Boolean = irqPending

    override fun cpuRead(address: Int): Byte {
        if (eeprom != null) {
            val eepromReg = if (submapper == 4) 0x600D else 0x800D
            if (address == eepromReg) return eeprom.read().toByte()
        }
        if (address < 0x8000) return 0
        val bank = if (address < 0xC000) (regs[0x8] and 0x0F) else (prgBankCount - 1)
        val offset = address and 0x3FFF
        return programRom[(bank * 0x4000 + offset) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val v = value.toUnsignedInt()
        val inRegWindow = when {
            submapper == 4 -> address in 0x6000..0x7FFF
            submapper == 0 || submapper == 5 -> address in 0x6000..0x7FFF || address in 0x8000..0xFFFF
            else -> false
        }
        if (inRegWindow) {
            writeRegister(address and 0x0F, v)
        }
    }

    private fun writeRegister(reg: Int, v: Int) {
        when (reg) {
            in 0..7 -> regs[reg] = v and 0xFF
            0x8 -> regs[0x8] = v and 0x0F
            0x9 -> regs[0x9] = v and 0x03
            0xA -> {
                irqEnable = (v and 0x01) != 0
                if (!irqEnable) irqPending = false
                irqCounter = ((regs[0xC] and 0xFF) shl 8) or (regs[0xB] and 0xFF)
            }
            0xB -> {
                regs[0xB] = v and 0xFF
                if (directIrqWrites) {
                    irqCounter = ((regs[0xC] and 0xFF) shl 8) or (regs[0xB] and 0xFF)
                }
            }
            0xC -> {
                regs[0xC] = v and 0xFF
                if (directIrqWrites) {
                    irqCounter = ((regs[0xC] and 0xFF) shl 8) or (regs[0xB] and 0xFF)
                }
            }
            0xD -> eeprom?.write(v)
        }
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) return 0
        val window = a ushr 10
        val bank = regs[window] and 0xFF
        return chrRom[(bank * 0x0400 + (a and 0x03FF)) and chrMask]
    }

    override fun ppuWrite(address: Int, value: Byte) {
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return when (regs[0x9] and 0x03) {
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

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        for (r in regs) out.writeInt(r)
        out.writeInt(irqCounter)
        out.writeBoolean(irqEnable)
        out.writeBoolean(irqPending)
        out.writeInt(submapper)
        if (eeprom != null) {
            out.writeBoolean(true)
            eeprom.saveState(out)
        } else {
            out.writeBoolean(false)
        }
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        for (i in regs.indices) regs[i] = input.readInt()
        irqCounter = input.readInt()
        irqEnable = input.readBoolean()
        irqPending = input.readBoolean()
        val savedSubmapper = input.readInt()
        val hasEeprom = input.readBoolean()
        if (hasEeprom && eeprom != null) {
            eeprom.loadState(input)
        }
        require(savedSubmapper == submapper) {
            "Mapper16 save state submapper mismatch: saved=$savedSubmapper, current=$submapper"
        }
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 16,
            type = "Bandai FCG (sub=$submapper)",
            banks = mapOf(
                "prgBank" to (regs[0x8] and 0x0F),
                "chrBank0" to regs[0],
                "chrBank1" to regs[1],
                "chrBank2" to regs[2],
                "chrBank3" to regs[3],
                "chrBank4" to regs[4],
                "chrBank5" to regs[5],
                "chrBank6" to regs[6],
                "chrBank7" to regs[7]
            ),
            registers = mapOf(
                "mirroring" to (regs[0x9] and 0x03)
            ),
            irqState = mapOf(
                "irqCounter" to irqCounter,
                "irqEnable" to if (irqEnable) 1 else 0,
                "irqPending" to if (irqPending) 1 else 0
            ),
            chrRam = null
        )
    }
}
