package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper71(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom

    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prgBankCount = programRom.size / 0x4000

    private var prgBank = 0

    private var bf9097Mode = false

    private var firehawkMirrorUpper: Boolean? = null

    override fun cpuRead(address: Int): Byte {
        return when {
            address < 0x8000 -> 0
            address < 0xC000 -> {
                val offset = address - 0x8000
                programRom[(prgBank * 0x4000 + offset) % programRom.size]
            }
            else -> {
                val offset = address - 0xC000
                val lastBank = (prgBankCount - 1).coerceAtLeast(0)
                programRom[(lastBank * 0x4000 + offset) % programRom.size]
            }
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address < 0x8000) return

        if (address == 0x9000) {
            bf9097Mode = true
            return
        }

        val v = value.toUnsignedInt()
        if (address >= 0xC000 || !bf9097Mode) {
            prgBank = v % prgBankCount.coerceAtLeast(1)
        } else {
            firehawkMirrorUpper = (v and 0x10) != 0
        }
    }

    override fun bankWindows(): BankWindows? = windows

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int = ((if (slot < 2) prgBank else (prgBankCount - 1).coerceAtLeast(0)) * 0x4000 + (slot and 1) * 0x2000) % programRom.size
        override fun chrOffset(page: Int): Int = page * 0x400
    }

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        return if (chrRom.isEmpty()) chrMemory.read(a) else chrRom[a]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) chrMemory.write(address and 0x1FFF, value)
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        firehawkMirrorUpper?.let {
            return if (it) Mapper.MirroringMode.ONE_SCREEN_UPPER
                   else Mapper.MirroringMode.ONE_SCREEN_LOWER
        }
        return when (gamePak.header.mirroring) {
            Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
            Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
        }
    }

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank)
        out.writeBoolean(bf9097Mode)
        out.writeBoolean(firehawkMirrorUpper == true)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank = input.readInt()
        bf9097Mode = input.readBoolean()
        firehawkMirrorUpper = if (input.readBoolean()) true else null
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 71,
            type = "Camerica BF909x",
            banks = mapOf("prgBank" to prgBank),
            registers = mapOf(
                "bf9097Mode" to if (bf9097Mode) 1 else 0,
                "firehawkMirrorUpper" to when (firehawkMirrorUpper) {
                    true -> 1
                    false -> 0
                    null -> -1
                }
            ),
            irqState = null,
            chrRam = chrMemory.snapshotBytes()
        )
    }
}
