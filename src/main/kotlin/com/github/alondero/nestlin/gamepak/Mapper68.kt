package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper68(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prgBankCount = programRom.size / 0x4000

    private val chrBanks = IntArray(4)

    private val ntRegs = IntArray(2)

    private var prgBank = 0

    private var mirroringMode = 0
    private var useChrForNametables = false

    private var usingExternalRom = false
    private var prgRamEnabled = false

    private val prgRam = ByteArray(0x2000)
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    private var licensingTimer = 0
    private val LICENSING_DURATION = 1024 * 105

    override var dataBus: Byte = 0

    init {
        prgBank = 0
    }

    override fun cpuRead(address: Int): Byte {
        if (address in 0x6000..0x7FFF) {
            return if (prgRamEnabled) prgRam[address - 0x6000] else dataBus
        }
        if (address in 0x8000..0xBFFF) {
            if (licensingTimer > 0) return dataBus
            val offset = address - 0x8000
            return programRom[(prgBank * 0x4000 + offset) % programRom.size]
        }
        if (address in 0xC000..0xFFFF) {
            val offset = address - 0xC000
            val bank = prgBankCount - 1
            return programRom[(bank * 0x4000 + offset) % programRom.size]
        }
        return dataBus
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x6000..0x7FFF) {
            prgRam[address - 0x6000] = value
            batteryDirty = true
            armLicensingTimer()
            return
        }
        if (address < 0x8000) return

        val v = value.toUnsignedInt()
        when (address and 0xF000) {
            0x8000 -> chrBanks[0] = v
            0x9000 -> chrBanks[1] = v
            0xA000 -> chrBanks[2] = v
            0xB000 -> chrBanks[3] = v
            0xC000 -> {
                ntRegs[0] = v or 0x80
            }
            0xD000 -> ntRegs[1] = v or 0x80
            0xE000 -> {
                mirroringMode = v and 0x03
                useChrForNametables = (v and 0x10) != 0
            }
            0xF000 -> {
                val externalPrg = (v and 0x08) == 0
                if (externalPrg && prgBankCount > 8) {
                    usingExternalRom = true
                    val external = 0x08 or ((v and 0x07) % (prgBankCount - 8))
                    prgBank = external
                } else {
                    usingExternalRom = false
                    prgBank = v and 0x07
                }
                prgRamEnabled = (v and 0x10) != 0
            }
        }
    }

    override fun ppuRead(address: Int): Byte {
        val masked = address and 0x1FFF
        if (chrRom.isEmpty()) {
            return chrMemory.read(masked)
        }
        val window = masked ushr 11
        return chrRom[(chrBanks[window] * 0x0800 + (masked and 0x07FF)) % chrRom.size]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) {
            chrMemory.write(address and 0x1FFF, value)
        }
    }

    override fun currentMirroring(): Mapper.MirroringMode = when (mirroringMode) {
        0 -> Mapper.MirroringMode.VERTICAL
        1 -> Mapper.MirroringMode.HORIZONTAL
        2 -> Mapper.MirroringMode.ONE_SCREEN_LOWER
        else -> Mapper.MirroringMode.ONE_SCREEN_UPPER
    }

    override fun tickCpuCycle() {
        if (licensingTimer <= 0) return
        licensingTimer--
    }

    private fun armLicensingTimer() {
        if (licensingTimer == 0) {
            licensingTimer = LICENSING_DURATION
        }
    }

    override val saveStateVersion: Int = 1

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        for (b in chrBanks) out.writeInt(b)
        out.writeInt(ntRegs[0])
        out.writeInt(ntRegs[1])
        out.writeInt(prgBank)
        out.writeInt(mirroringMode)
        out.writeBoolean(useChrForNametables)
        out.writeBoolean(usingExternalRom)
        out.writeBoolean(prgRamEnabled)
        out.writeInt(licensingTimer)
        chrMemory.serialize(out)
        out.write(prgRam)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        ntRegs[0] = input.readInt()
        ntRegs[1] = input.readInt()
        prgBank = input.readInt()
        mirroringMode = input.readInt()
        useChrForNametables = input.readBoolean()
        usingExternalRom = input.readBoolean()
        prgRamEnabled = input.readBoolean()
        licensingTimer = input.readInt()
        chrMemory.deserialize(input)
        input.readFully(prgRam)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 68,
            type = "Sunsoft-4",
            banks = mapOf(
                "prgBank" to prgBank,
                "chrBank0" to chrBanks[0],
                "chrBank1" to chrBanks[1],
                "chrBank2" to chrBanks[2],
                "chrBank3" to chrBanks[3],
            ),
            registers = mapOf(
                "mirroringMode" to mirroringMode,
                "useChrForNametables" to if (useChrForNametables) 1 else 0,
                "usingExternalRom" to if (usingExternalRom) 1 else 0,
                "prgRamEnabled" to if (prgRamEnabled) 1 else 0,
                "licensingTimer" to licensingTimer,
                "ntReg0" to ntRegs[0],
                "ntReg1" to ntRegs[1],
            ),
            irqState = null,
            chrRam = chrMemory.snapshotBytes(),
            prgRam = prgRam.copyOf(),
        )
    }
}