package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.readEnum
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper10(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val prgBankCount = programRom.size / 0x4000
    private val chrMask = if (chrRom.isEmpty()) 0 else chrRom.size - 1

    private val prgRam = ByteArray(0x2000)
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    private var prgBank = 0
    private var chrBank0FD = 0
    private var chrBank0FE = 0
    private var chrBank1FD = 0
    private var chrBank1FE = 0

    private var latch0Fe = true
    private var latch1Fe = true

    private var mirroringMode: Mapper.MirroringMode = when (gamePak.header.mirroring) {
        Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
        Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
    }

    override fun cpuRead(address: Int): Byte {
        if (address in 0x6000..0x7FFF) return prgRam[address - 0x6000]
        if (address < 0x8000) return 0
        val bank = if (address < 0xC000) prgBank else prgBankCount - 1
        val offset = address and 0x3FFF
        return programRom[(bank * 0x4000 + offset) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x6000..0x7FFF) {
            prgRam[address - 0x6000] = value
            batteryDirty = true
            return
        }
        if (address < 0x8000) return
        val v = value.toUnsignedInt()
        when (address and 0xF000) {
            0xA000 -> prgBank = v and 0x0F
            0xB000 -> chrBank0FD = v and 0x1F
            0xC000 -> chrBank0FE = v and 0x1F
            0xD000 -> chrBank1FD = v and 0x1F
            0xE000 -> chrBank1FE = v and 0x1F
            0xF000 -> mirroringMode = if ((v and 0x01) == 0) {
                Mapper.MirroringMode.VERTICAL
            } else {
                Mapper.MirroringMode.HORIZONTAL
            }
        }
    }

    override fun ppuRead(address: Int): Byte {
        val maskedAddress = address and 0x1FFF

        val bank = if (maskedAddress < 0x1000) {
            if (latch0Fe) chrBank0FE else chrBank0FD
        } else {
            if (latch1Fe) chrBank1FE else chrBank1FD
        }
        val offset = maskedAddress and 0x0FFF
        val byte = if (chrRom.isEmpty()) 0 else chrRom[(bank * 0x1000 + offset) and chrMask]

        when (maskedAddress and 0x1FF8) {
            0x0FD8 -> latch0Fe = false
            0x0FE8 -> latch0Fe = true
            0x1FD8 -> latch1Fe = false
            0x1FE8 -> latch1Fe = true
        }

        return byte
    }

    override fun ppuWrite(address: Int, value: Byte) {
    }

    override fun currentMirroring(): Mapper.MirroringMode = mirroringMode

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank)
        out.writeInt(chrBank0FD)
        out.writeInt(chrBank0FE)
        out.writeInt(chrBank1FD)
        out.writeInt(chrBank1FE)
        out.writeBoolean(latch0Fe)
        out.writeBoolean(latch1Fe)
        out.writeInt(mirroringMode.ordinal)
        out.write(prgRam)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank = input.readInt()
        chrBank0FD = input.readInt()
        chrBank0FE = input.readInt()
        chrBank1FD = input.readInt()
        chrBank1FE = input.readInt()
        latch0Fe = input.readBoolean()
        latch1Fe = input.readBoolean()
        mirroringMode = input.readEnum<Mapper.MirroringMode>()
        input.readFully(prgRam)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 10,
            type = "MMC4/FxROM",
            banks = mapOf(
                "prgBank" to prgBank,
                "chrBank0FD" to chrBank0FD,
                "chrBank0FE" to chrBank0FE,
                "chrBank1FD" to chrBank1FD,
                "chrBank1FE" to chrBank1FE
            ),
            registers = mapOf(
                "latch0" to if (latch0Fe) 0xFE else 0xFD,
                "latch1" to if (latch1Fe) 0xFE else 0xFD,
                "mirroring" to mirroringMode.ordinal
            ),
            irqState = null,
            chrRam = null,
            prgRam = prgRam.copyOf()
        )
    }
}
