package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper30(private val gamePak: GamePak, private val submapper: Int = 0) : Mapper {

    private val programRom = gamePak.programRom
    private val prgBankCount = (programRom.size / 0x4000).coerceAtLeast(1)
    private val lastPrgBank = prgBankCount - 1

    private val chrRam = ByteArray(0x8000)

    private var prgBank = 0
    private var chrBank = 0
    private var mirroringBit = if (submapper == 3) 1 else 0

    private val enableMirroringBit: Boolean =
        submapper == 3 ||
        (gamePak.header.fourScreen && gamePak.header.mirroring == Header.Mirroring.HORIZONTAL)

    private val fixedMirroring: Mapper.MirroringMode? = when {
        enableMirroringBit -> null
        submapper == 3 -> Mapper.MirroringMode.VERTICAL
        else -> when (gamePak.header.byte6Flags and 0x09) {
            1 -> Mapper.MirroringMode.VERTICAL
            9 -> Mapper.MirroringMode.ONE_SCREEN_LOWER
            else -> Mapper.MirroringMode.HORIZONTAL
        }
    }


    override fun cpuRead(address: Int): Byte {
        if (address < 0x8000) return 0
        val (bankIndex, windowBase) = if (address < 0xC000) {
            prgBank to 0x8000
        } else {
            lastPrgBank to 0xC000
        }
        return programRom[(bankIndex * 0x4000 + (address - windowBase)) % programRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address < 0x8000) return
        if (submapper == 4 && address < 0xC000) return

        val v = value.toUnsignedInt()
        prgBank = v and 0x1F
        chrBank = (v shr 5) and 0x03
        mirroringBit = (v shr 7) and 0x01
    }


    override fun ppuRead(address: Int): Byte {
        val masked = address and 0x1FFF
        return chrRam[(chrBank * 0x2000) + masked]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        chrRam[(chrBank * 0x2000) + (address and 0x1FFF)] = value
    }


    override fun currentMirroring(): Mapper.MirroringMode {
        if (submapper == 3) {
            return if (mirroringBit == 0) {
                Mapper.MirroringMode.HORIZONTAL
            } else {
                Mapper.MirroringMode.VERTICAL
            }
        }
        if (fixedMirroring != null) return fixedMirroring
        return if (mirroringBit == 0) {
            Mapper.MirroringMode.ONE_SCREEN_LOWER
        } else {
            Mapper.MirroringMode.ONE_SCREEN_UPPER
        }
    }

    override fun readNametableOverride(address: Int): Byte? {
        if (fixedMirroring != Mapper.MirroringMode.ONE_SCREEN_LOWER) return null
        if (address !in 0x2000..0x2FFF) return null
        val ntOffset = (address - 0x2000) and 0xFFF
        return chrRam[0x6000 + ntOffset]
    }

    override fun writeNametableOverride(address: Int, value: Byte): Boolean {
        if (fixedMirroring != Mapper.MirroringMode.ONE_SCREEN_LOWER) return false
        if (address !in 0x2000..0x2FFF) return false
        val ntOffset = (address - 0x2000) and 0xFFF
        chrRam[0x6000 + ntOffset] = value
        return true
    }


    override fun snapshot(): MapperStateSnapshot = MapperStateSnapshot(
        mapperId = 30,
        type = "UNROM512",
        banks = mapOf(
            "prgBank" to prgBank,
            "chrBank" to chrBank,
            "mirroringBit" to mirroringBit
        ),
        registers = emptyMap(),
        irqState = null,
        chrRam = ByteArray(chrRam.size) { i -> chrRam[i] },
        prgRam = null
    )

    override val saveStateVersion: Int = 1

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank)
        out.writeInt(chrBank)
        out.writeInt(mirroringBit)
        out.write(chrRam)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank = input.readInt()
        chrBank = input.readInt()
        mirroringBit = input.readInt()
        input.readFully(chrRam)
    }
}