package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper153(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val prgBankCount = programRom.size / 0x4000
    private val chrMask = if (chrRom.isEmpty()) 0 else chrRom.size - 1

    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val is512kPrg = prgBankCount > 16
    private var prgOuterBank = 0

    private val regs = IntArray(14)

    private val prgRam = ByteArray(0x2000)
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = if (gamePak.header.hasBattery) prgRam else null

    private var irqCounter = 0
    private var irqEnable = false
    private var irqPending = false

    override fun tickCpuCycle() {
        if (!irqEnable) return
        if (irqCounter == 0) irqPending = true
        irqCounter = (irqCounter - 1) and 0xFFFF
    }

    override fun isIrqPending(): Boolean = irqPending

    private fun prgOuter16(): Int = if (is512kPrg) (prgOuterBank shl 4) else 0

    override fun cpuRead(address: Int): Byte {
        if (address in 0x6000..0x7FFF) {
            return if ((regs[0xD] and 0x80) == 0) {
                prgRam[address - 0x6000]
            } else {
                val bank = prgOuter16() or (regs[0xD] and 0x0F)
                programRom[(bank * 0x4000 + (address - 0x6000)) % programRom.size]
            }
        }
        if (address < 0x8000) return 0
        val bank = when {
            address < 0xC000 -> prgOuter16() or (regs[0x8] and 0x0F)
            is512kPrg -> prgOuter16() or 0x0F
            else -> prgBankCount - 1
        }
        val offset = address and 0x3FFF
        return programRom[(bank * 0x4000 + offset) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val v = value.toUnsignedInt()
        when (address) {
            in 0x6000..0x7FFF -> {
                writeRegister(address and 0x0F, v)
                if ((regs[0xD] and 0x80) == 0) {
                    prgRam[address - 0x6000] = value
                    batteryDirty = true
                }
            }
        }
    }

    private fun writeRegister(reg: Int, v: Int) {
        when (reg) {
            in 0..7 -> {
                regs[reg] = v and 0xFF
                prgOuterBank = v and 0x01
            }
            0x8 -> regs[0x8] = v and 0x0F
            0x9 -> regs[0x9] = v and 0x03
            0xA -> {
                irqEnable = (v and 0x01) != 0
                if (!irqEnable) irqPending = false
                irqCounter = ((regs[0xC] and 0xFF) shl 8) or (regs[0xB] and 0xFF)
            }
            0xB -> regs[0xB] = v and 0xFF
            0xC -> regs[0xC] = v and 0xFF
            0xD -> regs[0xD] = v and 0xFF
        }
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) return chrMemory.read(a)
        val window = a ushr 10
        val bank = regs[window] and 0xFF
        return chrRom[(bank * 0x0400 + (a and 0x03FF)) and chrMask]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) chrMemory.write(address and 0x1FFF, value)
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
        out.write(prgRam)
        out.writeInt(irqCounter)
        out.writeBoolean(irqEnable)
        out.writeBoolean(irqPending)
        out.writeInt(prgOuterBank)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        for (i in regs.indices) regs[i] = input.readInt()
        input.readFully(prgRam)
        irqCounter = input.readInt()
        irqEnable = input.readBoolean()
        irqPending = input.readBoolean()
        prgOuterBank = input.readInt()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 153,
            type = "Bandai FCG-153",
            banks = mapOf(
                "prgBank" to (regs[0x8] and 0x0F),
                "prg6000Bank" to (regs[0xD] and 0x0F),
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
                "mirroring" to (regs[0x9] and 0x03),
                "dReg" to (regs[0xD] and 0xFF)
            ),
            irqState = mapOf(
                "irqCounter" to irqCounter,
                "irqEnable" to if (irqEnable) 1 else 0,
                "irqPending" to if (irqPending) 1 else 0
            ),
            chrRam = null,
            prgRam = prgRam.copyOf()
        )
    }
}
