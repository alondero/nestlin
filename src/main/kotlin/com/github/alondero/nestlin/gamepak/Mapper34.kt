package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper34(private val gamePak: GamePak, submapper: Int = 0) : Mapper {

    private enum class Variant { BNROM, NINA001 }

    private val variant: Variant = when {
        gamePak.header.isNes20 && submapper == 1 -> Variant.NINA001
        gamePak.header.isNes20 && submapper == 2 -> Variant.BNROM
        gamePak.chrRom.size > 0x2000 -> Variant.NINA001
        else -> Variant.BNROM
    }

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom

    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private var prgBank: Int = 0
    private var chrBank: Int = 0

    private var ninaPrgBank: Int = 0
    private var ninaChrBank0: Int = 0
    private var ninaChrBank1: Int = 0

    private val prgRam: ByteArray = ByteArray(0x2000)
    override var batteryDirty: Boolean = false

    override fun cpuRead(address: Int): Byte {
        return when (variant) {
            Variant.NINA001 -> when {
                address in 0x6000..0x7FFF -> prgRam[(address - 0x6000) and 0x1FFF]
                address in 0x8000..0xFFFF -> {
                    val bankOffset = ninaPrgBank * 0x8000
                    val offset = address - 0x8000
                    programRom[(bankOffset + offset) % programRom.size]
                }
                else -> 0
            }
            Variant.BNROM -> {
                if (address < 0x8000) return 0
                val bankOffset = prgBank * 0x8000
                val offset = address - 0x8000
                programRom[(bankOffset + offset) % programRom.size]
            }
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        when (variant) {
            Variant.NINA001 -> when (address) {
                0x7FFD -> ninaPrgBank = value.toUnsignedInt() and 0x01
                0x7FFE -> ninaChrBank0 = value.toUnsignedInt() and 0x0F
                0x7FFF -> ninaChrBank1 = value.toUnsignedInt() and 0x0F
                in 0x6000..0x7FFF -> {
                    prgRam[(address - 0x6000) and 0x1FFF] = value
                    batteryDirty = true
                }
            }
            Variant.BNROM -> {
                if (address in 0x8000..0xFFFF) {
                    val v = value.toUnsignedInt()
                    prgBank = v and 0x07
                    chrBank = (v shr 3) and 0x03
                }
            }
        }
    }

    override fun ppuRead(address: Int): Byte {
        val maskedAddress = address and 0x1FFF
        return when (variant) {
            Variant.NINA001 -> {
                if (chrRom.isEmpty()) {
                    chrMemory.read(maskedAddress)
                } else {
                    val bank = if (maskedAddress < 0x1000) ninaChrBank0 else ninaChrBank1
                    val base = if (maskedAddress < 0x1000) 0 else 0x1000
                    chrRom[(bank * 0x1000 + (maskedAddress - base)) % chrRom.size]
                }
            }
            Variant.BNROM -> {
                if (chrRom.isEmpty()) {
                    chrMemory.read(maskedAddress)
                } else {
                    chrRom[(chrBank * 0x2000 + maskedAddress) % chrRom.size]
                }
            }
        }
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) {
            chrMemory.write(address and 0x1FFF, value)
        }
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return when (gamePak.header.mirroring) {
            Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
            Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
        }
    }

    override fun batteryBackedRam(): ByteArray? = when (variant) {
        Variant.NINA001 -> prgRam
        Variant.BNROM -> null
    }

    override val saveStateVersion: Int = 3

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(variant.ordinal)
        out.writeInt(prgBank)
        out.writeInt(chrBank)
        out.writeInt(ninaPrgBank)
        out.writeInt(ninaChrBank0)
        out.writeInt(ninaChrBank1)
        out.write(prgRam)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        val loadedOrdinal = input.readInt()
        val loadedVariant = Variant.entries.getOrNull(loadedOrdinal)
        if (loadedVariant != variant) {
            val loadedName = loadedVariant?.name ?: "unknown($loadedOrdinal)"
            throw com.github.alondero.nestlin.SaveState.IncompatibleSaveStateException(
                "Mapper34 variant mismatch: save state was $loadedName " +
                    "but this cartridge's header decodes as $variant"
            )
        }
        prgBank = input.readInt()
        chrBank = input.readInt()
        ninaPrgBank = input.readInt()
        ninaChrBank0 = input.readInt()
        ninaChrBank1 = input.readInt()
        input.readFully(prgRam)
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return when (variant) {
            Variant.BNROM -> MapperStateSnapshot(
                mapperId = 34,
                type = "BNROM",
                banks = mapOf(
                    "variant" to 0,
                    "prgBank" to prgBank,
                    "chrBank" to chrBank
                ),
                registers = emptyMap(),
                irqState = null,
                chrRam = chrMemory.snapshotBytes(),
                prgRam = null
            )
            Variant.NINA001 -> MapperStateSnapshot(
                mapperId = 34,
                type = "NINA-001",
                banks = mapOf(
                    "variant" to 1,
                    "prgBank" to ninaPrgBank,
                    "chrBank0" to ninaChrBank0,
                    "chrBank1" to ninaChrBank1
                ),
                registers = emptyMap(),
                irqState = null,
                chrRam = chrMemory.snapshotBytes(),
                prgRam = prgRam.copyOf()
            )
        }
    }
}