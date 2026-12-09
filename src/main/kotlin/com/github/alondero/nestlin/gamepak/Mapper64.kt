package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper64(private val gamePak: GamePak) : Mapper4(gamePak) {

    private val reg = IntArray(16)
    private var regSelect = 0
    private var prgMode = false
    private var chrInvert = false
    private var chrMode1k = false

    private var cpuClockCounter = 0

    init {
        scanlineCounter.setReloadPlusOne(true)
    }


    override fun handleBankSelectWrite(value: Int) {
        regSelect = value and 0x0F
        prgMode = (value and 0x40) != 0
        chrInvert = (value and 0x80) != 0
        chrMode1k = (value and 0x20) != 0
    }

    override fun handleBankDataWrite(value: Int) {
        reg[regSelect] = value and 0xFF
    }


    override fun handleIrqReloadWrite(value: Int) {
        super.handleIrqReloadWrite(value)
        scanlineCounter.setCpuCycleMode((value and 0x01) != 0)
    }

    override fun tickCpuCycle() {
        if (scanlineCounter.isCpuCycleMode()) {
            cpuClockCounter = (cpuClockCounter + 1) and 0x03
            if (cpuClockCounter == 0) scanlineCounter.clock()
        }
    }

    override fun notifyA12Edge(rising: Boolean) {
        if (scanlineCounter.isCpuCycleMode()) return
        super.notifyA12Edge(rising)
    }


    override fun handlePrgRamProtectWrite(value: Int) {}
    override fun handlePrgRamWrite(address: Int, value: Byte) {}
    override fun batteryBackedRam(): ByteArray? = null


    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0

        val bank8k = when (address and 0xE000) {
            0x8000 -> if (prgMode) reg[15] else reg[6]
            0xA000 -> if (prgMode) reg[6] else reg[7]
            0xC000 -> if (prgMode) reg[7] else reg[15]
            else   -> prgBankCount - 1
        }
        val base = (bank8k % prgBankCount) * 0x2000
        return programRom[(base + (address and 0x1FFF)) % programRom.size]
    }


    override fun ppuRead(address: Int): Byte {
        if (chrRom.isEmpty()) return chrMemory.read(address and 0x1FFF)

        val a = address and 0x1FFF
        val inv = if (chrInvert) 4 else 0
        val slot = (a / 0x400) xor inv
        val bank1k = when (slot) {
            0 -> reg[0]
            1 -> if (chrMode1k) reg[8] else reg[0] + 1
            2 -> reg[1]
            3 -> if (chrMode1k) reg[9] else reg[1] + 1
            4 -> reg[2]
            5 -> reg[3]
            6 -> reg[4]
            else -> reg[5]
        }
        return chrRom[(bank1k * 0x400 + (a and 0x3FF)) % chrRom.size]
    }


    override fun saveState(out: DataOutput) {
        super.saveState(out)
        for (r in reg) out.writeInt(r)
        out.writeInt(regSelect)
        out.writeBoolean(prgMode)
        out.writeBoolean(chrInvert)
        out.writeBoolean(chrMode1k)
        out.writeInt(cpuClockCounter)
        out.writeBoolean(scanlineCounter.isCpuCycleMode())
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        for (i in reg.indices) reg[i] = input.readInt()
        regSelect = input.readInt()
        prgMode = input.readBoolean()
        chrInvert = input.readBoolean()
        chrMode1k = input.readBoolean()
        cpuClockCounter = input.readInt()
        scanlineCounter.setCpuCycleMode(input.readBoolean())
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 64,
            type = "Tengen RAMBO-1",
            banks = mapOf(
                "prgBank6" to reg[6],
                "prgBankA" to reg[7],
                "prgBankF" to reg[15],
                "chrBankR0" to reg[0],
                "chrBankR1" to reg[1],
                "chrBankR2" to reg[2],
                "chrBankR3" to reg[3],
                "chrBankR4" to reg[4],
                "chrBankR5" to reg[5],
                "chrBankR8" to reg[8],
                "chrBankR9" to reg[9]
            ),
            registers = mapOf(
                "regSelect" to regSelect,
                "prgMode" to if (prgMode) 1 else 0,
                "chrPrgInvert" to if (chrInvert) 1 else 0,
                "chrMode1k" to if (chrMode1k) 1 else 0
            ),
            irqState = mapOf(
                "irqLatch" to scanlineCounter.irqLatchValue(),
                "irqEnabled" to if (scanlineCounter.isIrqEnabled()) 1 else 0,
                "irqCounter" to scanlineCounter.irqCounterValue(),
                "irqPending" to if (scanlineCounter.isIrqPending()) 1 else 0,
                "a12ToggleCount" to 0
            ),
            chrRam = chrMemory.snapshotBytes(),
            prgRam = null
        )
    }
}
