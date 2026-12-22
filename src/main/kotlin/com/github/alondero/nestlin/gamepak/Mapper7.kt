package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper7(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom = ByteArray(0))
    private val prgBankCount = programRom.size / 0x8000
    private var prgBank = 0
    private var mirroringBit = 0

    private fun applyBusConflict(address: Int, value: Byte): Int {
        val bankOffset = prgBank * 0x8000
        val offset = address - 0x8000
        val romByte = programRom[(bankOffset + offset) % programRom.size].toUnsignedInt()
        return value.toUnsignedInt() and romByte
    }

    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0
        val bankOffset = prgBank * 0x8000
        val offset = address - 0x8000
        return programRom[(bankOffset + offset) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x8000..0xFFFF) {
            val valueInt = applyBusConflict(address, value)
            prgBank = valueInt and 0x07
            mirroringBit = (valueInt shr 4) and 0x01
        }
    }

    override fun bankWindows(): BankWindows? = windows

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int = (prgBank * 0x8000 + slot * 0x2000) % programRom.size
        override fun chrOffset(page: Int): Int = page * 0x400
    }

    override fun ppuRead(address: Int): Byte {
        return chrMemory.read(address and 0x1FFF)
    }

    override fun ppuWrite(address: Int, value: Byte) {
        chrMemory.write(address and 0x1FFF, value)
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return if (mirroringBit == 0) {
            Mapper.MirroringMode.ONE_SCREEN_LOWER
        } else {
            Mapper.MirroringMode.ONE_SCREEN_UPPER
        }
    }

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank)
        out.writeInt(mirroringBit)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank = input.readInt()
        mirroringBit = input.readInt()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 7,
            type = "AxROM",
            banks = mapOf(
                "prgBank" to prgBank,
                "mirroringBit" to mirroringBit
            ),
            registers = emptyMap(),
            irqState = null,
            chrRam = chrMemory.snapshotBytes()
        )
    }
}
