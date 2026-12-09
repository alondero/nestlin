package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper18(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom

    private val prgBank8Count = (programRom.size / 0x2000).coerceAtLeast(1)

    private val prgBanks = IntArray(3)

    private val chrBanks = IntArray(8)

    private val irqReloadValue = IntArray(4)
    private val irqMask = intArrayOf(0xFFFF, 0x0FFF, 0x00FF, 0x000F)
    private var irqCounter = 0
    private var irqCounterSize = 0
    private var irqEnabled = false
    private var irqPending = false

    private var mirroringControl = when (gamePak.header.mirroring) {
        Header.Mirroring.HORIZONTAL -> 0
        Header.Mirroring.VERTICAL -> 1
    }

    override fun cpuRead(address: Int): Byte {
        return when (address) {
            in 0x8000..0x9FFF -> readPrgBank(0, address - 0x8000)
            in 0xA000..0xBFFF -> readPrgBank(1, address - 0xA000)
            in 0xC000..0xDFFF -> readPrgBank(2, address - 0xC000)
            in 0xE000..0xFFFF -> readPrgBank(3, address - 0xE000)
            else -> dataBus
        }
    }

    private fun readPrgBank(bank: Int, offset: Int): Byte {
        val actualBank = when (bank) {
            3 -> prgBank8Count - 1
            else -> prgBanks[bank] % prgBank8Count
        }
        return programRom[actualBank * 0x2000 + (offset and 0x1FFF)]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val v = value.toUnsignedInt() and 0x0F
        val addr = address and 0xFFFF
        val highBit = (addr and 0x01) != 0
        when (addr and 0xF003) {
            0x8000, 0x8001 -> prgBanks[0] = updateBankByte(prgBanks[0], v, highBit)
            0x8002, 0x8003 -> prgBanks[1] = updateBankByte(prgBanks[1], v, highBit)
            0x9000, 0x9001 -> prgBanks[2] = updateBankByte(prgBanks[2], v, highBit)

            0xA000, 0xA001 -> chrBanks[0] = updateBankByte(chrBanks[0], v, highBit)
            0xA002, 0xA003 -> chrBanks[1] = updateBankByte(chrBanks[1], v, highBit)
            0xB000, 0xB001 -> chrBanks[2] = updateBankByte(chrBanks[2], v, highBit)
            0xB002, 0xB003 -> chrBanks[3] = updateBankByte(chrBanks[3], v, highBit)
            0xC000, 0xC001 -> chrBanks[4] = updateBankByte(chrBanks[4], v, highBit)
            0xC002, 0xC003 -> chrBanks[5] = updateBankByte(chrBanks[5], v, highBit)
            0xD000, 0xD001 -> chrBanks[6] = updateBankByte(chrBanks[6], v, highBit)
            0xD002, 0xD003 -> chrBanks[7] = updateBankByte(chrBanks[7], v, highBit)

            0xE000 -> irqReloadValue[0] = v
            0xE001 -> irqReloadValue[1] = v
            0xE002 -> irqReloadValue[2] = v
            0xE003 -> irqReloadValue[3] = v

            0xF000 -> {
                irqPending = false
                irqCounter = (irqReloadValue[0] and 0x0F) or
                    ((irqReloadValue[1] and 0x0F) shl 4) or
                    ((irqReloadValue[2] and 0x0F) shl 8) or
                    ((irqReloadValue[3] and 0x0F) shl 12)
            }

            0xF001 -> {
                irqPending = false
                irqEnabled = (v and 0x01) != 0
                irqCounterSize = when {
                    (v and 0x08) != 0 -> 3
                    (v and 0x04) != 0 -> 2
                    (v and 0x02) != 0 -> 1
                    else -> 0
                }
            }

            0xF002 -> mirroringControl = v and 0x03

            0xF003 -> {  }

            else -> { }
        }
    }

    private fun updateBankByte(current: Int, nibble: Int, high: Boolean): Int {
        return if (high) (current and 0x0F) or ((nibble and 0x0F) shl 4)
        else (current and 0xF0) or (nibble and 0x0F)
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        val window = a ushr 10
        val bank = chrBanks[window]
        if (chrRom.isEmpty()) return 0
        return chrRom[((bank and 0xFF) * 0x0400 + (a and 0x03FF)) % chrRom.size]
    }

    override fun ppuWrite(address: Int, value: Byte) {
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return when (mirroringControl and 0x03) {
            0 -> Mapper.MirroringMode.HORIZONTAL
            1 -> Mapper.MirroringMode.VERTICAL
            2 -> Mapper.MirroringMode.ONE_SCREEN_LOWER
            3 -> Mapper.MirroringMode.ONE_SCREEN_UPPER
            else -> Mapper.MirroringMode.HORIZONTAL
        }
    }


    override fun tickCpuCycle() {
        if (!irqEnabled) return
        val mask = irqMask[irqCounterSize]
        val counter = irqCounter and mask
        val next = (counter - 1) and mask
        irqCounter = (irqCounter and mask.inv()) or next
        if (next == 0) irqPending = true
    }

    override fun isIrqPending(): Boolean = irqPending


    override fun snapshot(): MapperStateSnapshot {
        val banks = mutableMapOf(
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
        )
        return MapperStateSnapshot(
            mapperId = 18,
            type = "Jaleco SS880006",
            banks = banks,
            registers = mapOf("mirroring" to (mirroringControl and 0x03)),
            irqState = mapOf(
                "irqCounter" to irqCounter,
                "irqCounterSize" to irqCounterSize,
                "irqEnabled" to if (irqEnabled) 1 else 0,
                "irqPending" to if (irqPending) 1 else 0
            ),
            chrRam = null
        )
    }


    override val saveStateVersion: Int = 1

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        for (b in prgBanks) out.writeInt(b)
        for (b in chrBanks) out.writeInt(b)
        for (n in irqReloadValue) out.writeInt(n)
        out.writeInt(irqCounter)
        out.writeInt(irqCounterSize)
        out.writeBoolean(irqEnabled)
        out.writeBoolean(irqPending)
        out.writeInt(mirroringControl)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        for (i in prgBanks.indices) prgBanks[i] = input.readInt()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        for (i in irqReloadValue.indices) irqReloadValue[i] = input.readInt()
        irqCounter = input.readInt()
        irqCounterSize = input.readInt()
        irqEnabled = input.readBoolean()
        irqPending = input.readBoolean()
        mirroringControl = input.readInt()
    }
}
