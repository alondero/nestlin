package com.github.alondero.nestlin.gamepak

import java.io.DataInput
import java.io.DataOutput

class Mapper119(private val gamePak: GamePak) : Mapper4(gamePak) {

    private val wrRam = Array(2) { ByteArray(0x200) }

    private var wrRamEnabled = false

    private var wrRamControl = 0


    override fun handleBankSelectWrite(value: Int) {
        super.handleBankSelectWrite(value)
        wrRamEnabled = (value and 0x20) != 0
    }

    override fun handlePrgRamProtectWrite(value: Int) {
        super.handlePrgRamProtectWrite(value)
        wrRamControl = value and 0xF0
    }


    override fun cpuRead(address: Int): Byte {
        if (address in 0x7000..0x73FF) {
            if (!wrRamEnabled) return 0
            val bank = (address shr 9) and 0x01
            if ((wrRamControl and BANK_READ_BITS[bank]) == 0) return 0
            return wrRam[bank][address and 0x1FF]
        }
        if (address < 0x7000) return 0
        return super.cpuRead(address)
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x7000..0x73FF) {
            if (!wrRamEnabled) return
            val bank = (address shr 9) and 0x01
            if ((wrRamControl and BANK_WRITE_BITS[bank]) == 0) return
            wrRam[bank][address and 0x1FF] = value
            return
        }
        if (address < 0x8000) return
        super.cpuWrite(address, value)
    }

    private companion object {
        val BANK_READ_BITS = intArrayOf(0x20, 0x80)
        val BANK_WRITE_BITS = intArrayOf(0x10, 0x40)
    }

    override fun batteryBackedRam(): ByteArray? = null


    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.write(wrRam[0])
        out.write(wrRam[1])
        out.writeBoolean(wrRamEnabled)
        out.writeInt(wrRamControl)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        input.readFully(wrRam[0])
        input.readFully(wrRam[1])
        wrRamEnabled = input.readBoolean()
        wrRamControl = input.readInt()
    }

    override fun snapshot(): MapperStateSnapshot {
        val base = super.snapshot()
        return base.copy(
            mapperId = 119,
            type = "MMC6",
            registers = base.registers + mapOf(
                "wrRamEnabled" to if (wrRamEnabled) 1 else 0,
                "wrRamControl" to wrRamControl
            ),
            prgRam = wrRam[0] + wrRam[1]
        )
    }
}