package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

open class Mapper4(private val gamePak: GamePak) : Mapper {

    protected val programRom = gamePak.programRom
    protected val chrRom = gamePak.chrRom
    protected val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    protected val prgBankCount = programRom.size / 0x2000

    protected var prgBank6 = 0
    protected var prgBankA = 1

    protected var chrBanks = IntArray(6) { 0 }

    protected val prgRam = ByteArray(0x2000)
    private var prgRamEnabled = true
    private var prgRamWriteProtect = false
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    protected var bankSelect = 0
    private var chrPrgInvert = false
    private var prgMode = false

    protected val scanlineCounter = ScanlineCounter()

    private var mirroringOverride: Mapper.MirroringMode? = null

    override var dataBus: Byte = 0

    override fun notifyA12Edge(rising: Boolean) {
        if (!rising) return
        scanlineCounter.clock()
    }

    override fun cpuRead(address: Int): Byte {
        if (address in 0x6000..0x7FFF) {
            return if (prgRamEnabled) prgRam[address - 0x6000] else 0
        }
        if (address < 0x8000) return 0

        return when (address and 0xE000) {
            0x8000 -> {
                val bank = if (prgMode) (prgBankCount - 2).coerceAtLeast(0) else prgBank6
                programRom[(bank * 0x2000 + (address - 0x8000)) % programRom.size]
            }
            0xA000 -> {
                programRom[(prgBankA * 0x2000 + (address - 0xA000)) % programRom.size]
            }
            0xC000 -> {
                val bank = if (prgMode) prgBank6 else (prgBankCount - 2).coerceAtLeast(0)
                programRom[(bank * 0x2000 + (address - 0xC000)) % programRom.size]
            }
            0xE000 -> {
                val bank = (prgBankCount - 1).coerceAtLeast(0)
                programRom[(bank * 0x2000 + (address - 0xE000)) % programRom.size]
            }
            else -> 0
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        if (address in 0x6000..0x7FFF) {
            handlePrgRamWrite(address, value)
            return
        }
        if (address < 0x8000) return

        val v = value.toUnsignedInt()
        when (address and 0xE001) {
            0x8000 -> handleBankSelectWrite(v)
            0x8001 -> handleBankDataWrite(v)
            0xA000 -> handleMirroringWrite(v)
            0xA001 -> handlePrgRamProtectWrite(v)
            0xC000 -> handleIrqLatchWrite(v)
            0xC001 -> handleIrqReloadWrite(v)
            0xE000 -> handleIrqDisableWrite()
            0xE001 -> handleIrqEnableWrite()
        }
    }

    protected open fun handlePrgRamWrite(address: Int, value: Byte) {
        if (prgRamEnabled && !prgRamWriteProtect) {
            prgRam[address - 0x6000] = value
            batteryDirty = true
        }
    }

    protected open fun handleBankSelectWrite(value: Int) {
        bankSelect = value and 0x07
        prgMode = (value and 0x40) != 0
        chrPrgInvert = (value and 0x80) != 0
    }

    protected open fun handleBankDataWrite(value: Int) {
        setBank(bankSelect, value)
    }

    protected open fun handleMirroringWrite(value: Int) {
        mirroringOverride = if ((value and 0x01) != 0) {
            Mapper.MirroringMode.HORIZONTAL
        } else {
            Mapper.MirroringMode.VERTICAL
        }
    }

    protected open fun handlePrgRamProtectWrite(value: Int) {
        prgRamEnabled = (value and 0x80) != 0
        prgRamWriteProtect = (value and 0x40) != 0
    }

    protected open fun handleIrqLatchWrite(value: Int) {
        scanlineCounter.writeLatch(value)
    }

    protected open fun handleIrqReloadWrite(value: Int) {
        scanlineCounter.triggerReload()
    }

    protected open fun handleIrqDisableWrite() {
        scanlineCounter.setEnabled(false)
    }

    protected open fun handleIrqEnableWrite() {
        scanlineCounter.setEnabled(true)
    }

    protected fun resetBankingModes() {
        prgMode = false
        chrPrgInvert = false
    }

    private fun setBank(bankIndex: Int, value: Int) {
        when {
            chrPrgInvert -> {
                when (bankIndex) {
                    in 0..5 -> chrBanks[bankIndex] = value
                    6 -> prgBank6 = value and 0x3F
                    7 -> prgBankA = value and 0x3F
                }
            }
            else -> {
                when (bankIndex) {
                    0, 1 -> chrBanks[bankIndex] = value
                    in 2..5 -> chrBanks[bankIndex] = value
                    6 -> prgBank6 = value and 0x3F
                    7 -> prgBankA = value and 0x3F
                }
            }
        }
    }

    override fun bankWindows(): BankWindows? = if (this::class == Mapper4::class) windows else null

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = requireNotNull(chrMemory.backing)
        override fun prgOffset(slot: Int): Int {
            val fixed = (prgBankCount - 2).coerceAtLeast(0)
            val bank = when (slot) {
                0 -> if (prgMode) fixed else prgBank6
                1 -> prgBankA
                2 -> if (prgMode) prgBank6 else fixed
                else -> (prgBankCount - 1).coerceAtLeast(0)
            }
            return (bank * 0x2000) % programRom.size
        }
        override fun chrOffset(page: Int): Int {
            if (chrRom.isEmpty()) return page * 0x400
            val window = if (chrPrgInvert) page xor 4 else page
            val bank = if (window < 4) (chrBanks[window shr 1] and 0xFE) + (window and 1) else chrBanks[window - 2]
            return (bank * 0x400) % chrRom.size
        }
        override val scanlineCounter: ScanlineCounter get() = this@Mapper4.scanlineCounter
    }

    override fun ppuRead(address: Int): Byte {
        val maskedAddress = address and 0x1FFF

        if (chrRom.isEmpty()) {
            return chrMemory.read(maskedAddress)
        }

        return if (chrPrgInvert) {
            when (maskedAddress) {
                in 0x0000..0x03FF -> chrRom[(chrBanks[2] * 0x0400 + maskedAddress) % chrRom.size]
                in 0x0400..0x07FF -> chrRom[(chrBanks[3] * 0x0400 + (maskedAddress - 0x0400)) % chrRom.size]
                in 0x0800..0x0BFF -> chrRom[(chrBanks[4] * 0x0400 + (maskedAddress - 0x0800)) % chrRom.size]
                in 0x0C00..0x0FFF -> chrRom[(chrBanks[5] * 0x0400 + (maskedAddress - 0x0C00)) % chrRom.size]
                in 0x1000..0x17FF -> chrRom[((chrBanks[0] and 0xFE) * 0x0400 + (maskedAddress - 0x1000)) % chrRom.size]
                in 0x1800..0x1FFF -> chrRom[((chrBanks[1] and 0xFE) * 0x0400 + (maskedAddress - 0x1800)) % chrRom.size]
                else -> chrRom[maskedAddress % chrRom.size]
            }
        } else {
            when {
                maskedAddress < 0x0800 -> chrRom[((chrBanks[0] and 0xFE) * 0x0400 + maskedAddress) % chrRom.size]
                maskedAddress < 0x1000 -> chrRom[((chrBanks[1] and 0xFE) * 0x0400 + (maskedAddress - 0x0800)) % chrRom.size]
                maskedAddress < 0x1400 -> chrRom[(chrBanks[2] * 0x0400 + (maskedAddress - 0x1000)) % chrRom.size]
                maskedAddress < 0x1800 -> chrRom[(chrBanks[3] * 0x0400 + (maskedAddress - 0x1400)) % chrRom.size]
                maskedAddress < 0x1C00 -> chrRom[(chrBanks[4] * 0x0400 + (maskedAddress - 0x1800)) % chrRom.size]
                maskedAddress < 0x2000 -> chrRom[(chrBanks[5] * 0x0400 + (maskedAddress - 0x1C00)) % chrRom.size]
                else -> chrRom[maskedAddress % chrRom.size]
            }
        }
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) {
            chrMemory.write(address and 0x1FFF, value)
        }
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return mirroringOverride ?: when (gamePak.header.mirroring) {
            Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
            Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
        }
    }

    override fun acknowledgeIrq() {
        scanlineCounter.acknowledgeIrq()
    }

    override fun isIrqPending(): Boolean = scanlineCounter.isIrqPending()

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prgBank6)
        out.writeInt(prgBankA)
        for (b in chrBanks) out.writeInt(b)
        out.write(prgRam)
        out.writeBoolean(prgRamEnabled)
        out.writeBoolean(prgRamWriteProtect)
        out.writeInt(bankSelect)
        out.writeBoolean(chrPrgInvert)
        out.writeBoolean(prgMode)
        scanlineCounter.saveState(out)
        out.writeInt(mirroringOverride?.ordinal ?: -1)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prgBank6 = input.readInt()
        prgBankA = input.readInt()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        input.readFully(prgRam)
        prgRamEnabled = input.readBoolean()
        prgRamWriteProtect = input.readBoolean()
        bankSelect = input.readInt()
        chrPrgInvert = input.readBoolean()
        prgMode = input.readBoolean()
        scanlineCounter.loadState(input)
        val mirrorOrd = input.readInt()
        mirroringOverride = if (mirrorOrd < 0) {
            null
        } else {
            Mapper.MirroringMode.entries.getOrNull(mirrorOrd)
                ?: throw com.github.alondero.nestlin.SaveState.IncompatibleSaveStateException(
                    "Invalid mirroring override ordinal $mirrorOrd",
                )
        }
        chrMemory.deserialize(input)
    }

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = 4,
            type = "MMC3/TxROM",
            banks = mapOf(
                "prgBank6" to prgBank6,
                "prgBankA" to prgBankA,
                "chrBankR0" to chrBanks[0],
                "chrBankR1" to chrBanks[1],
                "chrBankR2" to chrBanks[2],
                "chrBankR3" to chrBanks[3],
                "chrBankR4" to chrBanks[4],
                "chrBankR5" to chrBanks[5]
            ),
            registers = mapOf(
                "bankSelect" to bankSelect,
                "chrPrgInvert" to if (chrPrgInvert) 1 else 0,
                "prgMode" to if (prgMode) 1 else 0
            ),
            irqState = mapOf(
                "irqLatch" to scanlineCounter.irqLatchValue(),
                "irqEnabled" to if (scanlineCounter.isIrqEnabled()) 1 else 0,
                "irqCounter" to scanlineCounter.irqCounterValue(),
                "irqPending" to if (scanlineCounter.isIrqPending()) 1 else 0,
                "a12ToggleCount" to 0
            ),
            chrRam = chrMemory.snapshotBytes(),
            prgRam = prgRam.copyOf()
        )
    }
}
