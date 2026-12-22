package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper1(private val gamePak: GamePak) : Mapper {

    private var shiftReg = 0x10
    private var controlReg = (when (gamePak.header.mirroring) {
        Header.Mirroring.HORIZONTAL -> 0x0D
        Header.Mirroring.VERTICAL -> 0x0E
    }).toByte()
    private var chrBank0 = 0
    private var chrBank1 = 0
    private var prgBank = 0

    private var cpuCycle = 0L
    private var lastSerialWriteCycle = NO_SERIAL_WRITE

    private val chrMemory: ChrMemory = ChrMemory.default(gamePak.chrRom)
    private val chrRom = gamePak.chrRom

    private val programRom = gamePak.programRom
    private val prgBankCount = programRom.size / 0x4000

    private val prgRam = ByteArray(0x2000)
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    override fun cpuRead(address: Int): Byte {
        if (address in 0x6000..0x7FFF) {
            return prgRam[address - 0x6000]
        }
        if (address < 0x8000) return 0
        return programRom[prgIndex(address)]
    }

    private fun prgIndex(address: Int): Int {
        val prgMode = controlReg.toUnsignedInt() shr 2 and 0x03
        val lowWindow = address < 0xC000
        val offset = if (lowWindow) address - 0x8000 else address - 0xC000

        val is512k = prgBankCount > 16
        val outer = if (is512k) (chrBank0 and 0x10) else 0
        val prgLow = prgBank and 0x0F

        val bank = when (prgMode) {
            0, 1 -> {
                val base = outer or (prgBank and 0x0E)
                if (lowWindow) base else base + 1
            }
            2 -> {
                if (lowWindow) outer else (outer or prgLow)
            }
            else  -> {
                if (lowWindow) (outer or prgLow)
                else if (is512k) (outer or 0x0F) else (prgBankCount - 1)
            }
        }
        return (bank * 0x4000 + offset) % programRom.size
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x6000..0x7FFF) {
            prgRam[address - 0x6000] = value
            batteryDirty = true
            return
        }
        if (address < 0x8000) return

        val isReset = value.toUnsignedInt() and 0x80 != 0
        val consecutive = lastSerialWriteCycle != NO_SERIAL_WRITE &&
            (cpuCycle - lastSerialWriteCycle) < 2L
        lastSerialWriteCycle = cpuCycle
        if (consecutive && !isReset) return

        if (isReset) {
            shiftReg = 0x10
            controlReg = (controlReg.toUnsignedInt() or 0x0C).toByte()
            return
        }

        val completing = (shiftReg and 0x01) != 0

        shiftReg = (shiftReg shr 1) or ((value.toUnsignedInt() and 0x01) shl 4)

        if (completing) {
            when ((address shr 13) and 0x03) {
                0 -> controlReg = (shiftReg and 0x1F).toByte()
                1 -> chrBank0 = shiftReg and 0x1F
                2 -> chrBank1 = shiftReg and 0x1F
                3 -> prgBank = shiftReg and 0x1F
            }
            shiftReg = 0x10
        }
    }

    override fun tickCpuCycle() {
        cpuCycle++
    }

    override fun bankWindows(): BankWindows? = windows

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int {
            val address = 0x8000 + slot * 0x2000
            return prgIndex(address)
        }
        override fun chrOffset(page: Int): Int = chrIndex(page * 0x400)
        override fun advanceCpuCycles(cycles: Int) {
            cpuCycle += cycles
        }
    }

    override fun ppuRead(address: Int): Byte {
        if (chrRom.isEmpty()) {
            return chrMemory.read(address and 0x1FFF)
        }
        return chrRom[chrIndex(address)]
    }

    private fun chrIndex(address: Int): Int {
        if (chrRom.isEmpty()) return address and 0x1FFF
        val chrMode = if (controlReg.isBitSet(4)) 1 else 0
        return if (chrMode == 0) {
            val bankBase = (chrBank0 and 0x1E)
            val offset = address and 0x1FFF
            if (offset < 0x1000) {
                (bankBase * 0x1000 + offset) % chrRom.size
            } else {
                (((bankBase + 1) * 0x1000) + (offset - 0x1000)) % chrRom.size
            }
        } else {
            if (address < 0x1000) {
                (chrBank0 * 0x1000 + address) % chrRom.size
            } else {
                (chrBank1 * 0x1000 + (address - 0x1000)) % chrRom.size
            }
        }
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) {
            chrMemory.write(address and 0x1FFF, value)
        }
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return when (controlReg.toUnsignedInt() and 0x03) {
            0 -> Mapper.MirroringMode.ONE_SCREEN_LOWER
            1 -> Mapper.MirroringMode.ONE_SCREEN_UPPER
            2 -> Mapper.MirroringMode.VERTICAL
            else -> Mapper.MirroringMode.HORIZONTAL
        }
    }

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(shiftReg)
        out.writeByte(controlReg.toInt())
        out.writeInt(chrBank0)
        out.writeInt(chrBank1)
        out.writeInt(prgBank)
        chrMemory.serialize(out)
        out.write(prgRam)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        shiftReg = input.readInt()
        controlReg = input.readByte()
        chrBank0 = input.readInt()
        chrBank1 = input.readInt()
        prgBank = input.readInt()
        chrMemory.deserialize(input)
        input.readFully(prgRam)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 1,
            type = "MMC1",
            banks = mapOf(
                "prgBank" to prgBank,
                "chrBank0" to chrBank0,
                "chrBank1" to chrBank1
            ),
            registers = mapOf(
                "controlReg" to controlReg.toUnsignedInt(),
                "shiftReg" to shiftReg
            ),
            irqState = null,
            chrRam = chrMemory.snapshotBytes(),
            prgRam = prgRam.copyOf()
        )
    }

    private companion object {
        const val NO_SERIAL_WRITE = Long.MIN_VALUE
    }
}
