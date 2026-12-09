package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Mapper5(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    val prgBankCount = programRom.size / 0x2000

    private var prgBank8000 = 0
    private var prgBankA000 = 1
    private var prgBankC000 = 2

    private val prgRam = ByteArray(0x2000)
    private var prgRamEnabled = true
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    private val exRam = ByteArray(0x400)
    private var exRamEnabled = false

    private var control = 0

    private var prgMode = 3

    private var chrMode8k = true

    private var chrBank = 0

    private var fillModeEnabled = false
    private var fillTile = 0
    private var fillPalette = 0
    private var fillAttribute = 0

    private var irqEnabled = false
    private var irqLatch = 0
    private var irqCounter = 0
    private var irqPending = false
    private var irqEnablePending = false

    private var multiplicand = 0
    private var multiplier = 0

    override fun cpuRead(address: Int): Byte {
        if (address in 0x5C00..0x5FFF) {
            return if (exRamEnabled) exRam[address - 0x5C00] else 0
        }

        if (address in 0x6000..0x7FFF) {
            return if (prgRamEnabled) prgRam[address - 0x6000] else 0
        }

        if (address < 0x8000) return 0

        val offset = address - 0x8000
        val bankSize = 0x2000

        return when (address and 0xE000) {
            0x8000 -> {
                val bank = when (prgMode) {
                    0 -> (prgBank8000 and 0xFE)
                    1 -> 0
                    2 -> prgBank8000
                    else -> prgBank8000
                }
                programRom[(bank * bankSize + offset) % programRom.size]
            }
            0xA000 -> {
                val bank = when (prgMode) {
                    0 -> ((prgBank8000 and 0xFE) + 1)
                    1 -> prgBankA000
                    2 -> (prgBankCount - 1)
                    else -> prgBankA000
                }
                programRom[(bank * bankSize + (address - 0xA000)) % programRom.size]
            }
            0xC000 -> {
                val bank = when (prgMode) {
                    0 -> (prgBankCount - 2)
                    1 -> (prgBankCount - 2)
                    2 -> prgBankC000
                    else -> prgBankC000
                }
                programRom[(bank * bankSize + (address - 0xC000)) % programRom.size]
            }
            0xE000 -> {
                programRom[((prgBankCount - 1) * bankSize + (address - 0xE000)) % programRom.size]
            }
            else -> 0
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val valueInt = value.toUnsignedInt()

        if (address in 0x5C00..0x5FFF) {
            if (exRamEnabled) {
                exRam[address - 0x5C00] = value
            }
            return
        }

        if (address in 0x6000..0x7FFF) {
            if (prgRamEnabled && (control and 0x04) == 0) {
                prgRam[address - 0x6000] = value
                batteryDirty = true
            }
            return
        }

        if (address in 0x5000..0x500F) {
            when (address) {
                0x5000 -> {
                    val oldExRamEnabled = exRamEnabled
                    control = valueInt
                    exRamEnabled = (valueInt and 0x02) != 0
                    prgRamEnabled = (valueInt and 0x08) != 0
                    fillModeEnabled = (valueInt and 0x01) != 0
                    prgMode = (valueInt shr 6) and 0x03
                    chrMode8k = (valueInt and 0x40) == 0

                    if (!oldExRamEnabled && exRamEnabled) {
                    }
                }
                0x5001 -> {
                    chrBank = valueInt and 0x07
                }
                0x5002 -> {
                    fillTile = valueInt
                }
                0x5003 -> {
                    fillPalette = valueInt and 0x07
                }
                0x5004 -> {
                    fillAttribute = valueInt
                }
            }
            return
        }

        if (address == 0x5203) {
            multiplicand = valueInt
            return
        }
        if (address == 0x5204) {
            multiplier = valueInt
            return
        }

        if (address in 0x5000..0x5003) {
        }

        if (address in 0x8000..0x9FFF) {
            if ((address and 0x01) == 0) {
                val bankNum = valueInt and 0x7F
                prgBank8000 = bankNum
            } else {
            }
            return
        }

        if (address in 0xA000..0xBFFF) {
            if ((address and 0x01) == 0) {
                prgBankA000 = valueInt and 0x7F
            }
            return
        }

        if (address in 0xC000..0xDFFF) {
            if ((address and 0x01) == 0) {
                prgBankC000 = valueInt and 0x7F
            }
            return
        }

        if (address in 0xE000..0xFFFF) {
        }
    }

    override fun ppuRead(address: Int): Byte {
        val maskedAddress = address and 0x1FFF

        if (chrRom.isEmpty()) {
            return chrMemory.read(maskedAddress)
        }

        return if (chrMode8k) {
            val bankBase = chrBank * 0x2000
            chrRom[(bankBase + maskedAddress) % chrRom.size]
        } else {
            val bankSize = 0x1000
            if (maskedAddress < 0x1000) {
                chrRom[(chrBank * bankSize + maskedAddress) % chrRom.size]
            } else {
                chrRom[((chrBank + 1) * bankSize + (maskedAddress - 0x1000)) % chrRom.size]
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

    override fun notifyA12Edge(rising: Boolean) {
        if (!rising) return

        if (irqCounter == 0) {
            irqCounter = irqLatch
        } else {
            irqCounter--
        }

        if (irqCounter == 0 && irqEnabled) {
            irqPending = true
        }
    }

    override fun acknowledgeIrq() {
        irqPending = false
    }

    override fun isIrqPending(): Boolean = irqPending

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank8000)
        out.writeInt(prgBankA000)
        out.writeInt(prgBankC000)
        out.write(prgRam)
        out.writeBoolean(prgRamEnabled)
        out.write(exRam)
        out.writeBoolean(exRamEnabled)
        out.writeInt(control)
        out.writeInt(prgMode)
        out.writeBoolean(chrMode8k)
        out.writeInt(chrBank)
        out.writeBoolean(fillModeEnabled)
        out.writeInt(fillTile)
        out.writeInt(fillPalette)
        out.writeInt(fillAttribute)
        out.writeBoolean(irqEnabled)
        out.writeInt(irqLatch)
        out.writeInt(irqCounter)
        out.writeBoolean(irqPending)
        out.writeBoolean(irqEnablePending)
        out.writeInt(multiplicand)
        out.writeInt(multiplier)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank8000 = input.readInt()
        prgBankA000 = input.readInt()
        prgBankC000 = input.readInt()
        input.readFully(prgRam)
        prgRamEnabled = input.readBoolean()
        input.readFully(exRam)
        exRamEnabled = input.readBoolean()
        control = input.readInt()
        prgMode = input.readInt()
        chrMode8k = input.readBoolean()
        chrBank = input.readInt()
        fillModeEnabled = input.readBoolean()
        fillTile = input.readInt()
        fillPalette = input.readInt()
        fillAttribute = input.readInt()
        irqEnabled = input.readBoolean()
        irqLatch = input.readInt()
        irqCounter = input.readInt()
        irqPending = input.readBoolean()
        irqEnablePending = input.readBoolean()
        multiplicand = input.readInt()
        multiplier = input.readInt()
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 5,
            type = "MMC5/ExROM",
            banks = mapOf(
                "prgBank8000" to prgBank8000,
                "prgBankA000" to prgBankA000,
                "prgBankC000" to prgBankC000,
                "chrBank" to chrBank
            ),
            registers = mapOf(
                "control" to control,
                "prgMode" to prgMode,
                "chrMode8k" to if (chrMode8k) 1 else 0,
                "fillModeEnabled" to if (fillModeEnabled) 1 else 0,
                "fillTile" to fillTile,
                "fillPalette" to fillPalette,
                "multiplicand" to multiplicand,
                "multiplier" to multiplier,
                "irqEnabled" to if (irqEnabled) 1 else 0,
                "irqLatch" to irqLatch,
                "irqCounter" to irqCounter,
                "irqPending" to if (irqPending) 1 else 0
            ),
            irqState = mapOf(
                "irqPending" to irqPending
            ),
            chrRam = chrMemory.snapshotBytes(),
            prgRam = prgRam.copyOf()
        )
    }
}
