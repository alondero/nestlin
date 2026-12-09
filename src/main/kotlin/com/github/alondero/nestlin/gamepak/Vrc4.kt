package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

abstract class Vrc4(protected val gamePak: GamePak) : Mapper {

    protected val programRom: ByteArray = gamePak.programRom
    protected val chrRom: ByteArray = gamePak.chrRom
    protected val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prgBankCount = (programRom.size / 0x2000).coerceAtLeast(1)

    private val prgRam = ByteArray(0x2000)
    private var wramEnabled = false
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    protected var prg0 = 0
    protected var prg1 = 0
    private var prgSwapMode = false

    protected val chrBanks = IntArray(8)

    protected var mirroringMode: Int = -1

    private var irqLatch = 0
    private var irqCounter = 0
    private var irqPrescaler = 341
    private var irqModeCycle = false
    private var irqEnabled = false
    private var irqEnableAfterAck = false
    private var irqPending = false

    protected abstract fun decodeSubRegister(address: Int): Int

    override fun cpuRead(address: Int): Byte {
        return when {
            address in 0x6000..0x7FFF -> {
                if (wramEnabled) prgRam[address - 0x6000] else 0
            }
            address in 0x8000..0x9FFF -> {
                val bank = if (prgSwapMode) (prgBankCount - 2).coerceAtLeast(0) else prg0
                programRom[(bank * 0x2000 + (address - 0x8000)) % programRom.size]
            }
            address in 0xA000..0xBFFF -> {
                programRom[(prg1 * 0x2000 + (address - 0xA000)) % programRom.size]
            }
            address in 0xC000..0xDFFF -> {
                val bank = if (prgSwapMode) prg0 else (prgBankCount - 2).coerceAtLeast(0)
                programRom[(bank * 0x2000 + (address - 0xC000)) % programRom.size]
            }
            address in 0xE000..0xFFFF -> {
                val last = (prgBankCount - 1).coerceAtLeast(0)
                programRom[(last * 0x2000 + (address - 0xE000)) % programRom.size]
            }
            else -> 0
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val v = value.toUnsignedInt()
        if (address in 0x6000..0x7FFF) {
            if (wramEnabled) {
                prgRam[address - 0x6000] = value
                batteryDirty = true
            }
            return
        }
        if (address < 0x8000) return

        val sub = decodeSubRegister(address)
        when (address and 0xF000) {
            0x8000 -> prg0 = v and 0x1F
            0x9000 -> write9(sub, v)
            0xA000 -> prg1 = v and 0x1F
            in 0xB000..0xE000 -> writeChr(address and 0xF000, sub, v)
            0xF000 -> writeIrq(sub, v)
        }
    }

    private fun write9(sub: Int, v: Int) {
        when (sub) {
            0, 1 -> mirroringMode = v and 0x03
            2, 3 -> {
                prgSwapMode = (v and 0x02) != 0
                wramEnabled = (v and 0x01) != 0
            }
        }
    }

    protected fun writeChr(group: Int, sub: Int, v: Int) {
        val bankBase = ((group shr 12) - 0xB) * 2
        val bank = bankBase + (sub shr 1)
        val high = (sub and 0x01) != 0
        chrBanks[bank] = if (high) {
            (chrBanks[bank] and 0x0F) or ((v and 0x1F) shl 4)
        } else {
            (chrBanks[bank] and 0x1F0) or (v and 0x0F)
        }
    }

    private fun writeIrq(sub: Int, v: Int) {
        when (sub) {
            0 -> irqLatch = (irqLatch and 0xF0) or (v and 0x0F)
            1 -> irqLatch = (irqLatch and 0x0F) or ((v and 0x0F) shl 4)
            2 -> {
                irqEnableAfterAck = (v and 0x01) != 0
                irqEnabled = (v and 0x02) != 0
                irqModeCycle = (v and 0x04) != 0
                irqPending = false
                if (irqEnabled) {
                    irqCounter = irqLatch
                    irqPrescaler = 341
                }
            }
            3 -> {
                irqPending = false
                irqEnabled = irqEnableAfterAck
            }
        }
    }

    override fun tickCpuCycle() {
        if (!irqEnabled) return
        if (irqModeCycle) {
            clockIrqCounter()
        } else {
            irqPrescaler -= 3
            if (irqPrescaler <= 0) {
                irqPrescaler += 341
                clockIrqCounter()
            }
        }
    }

    private fun clockIrqCounter() {
        if (irqCounter == 0xFF) {
            irqCounter = irqLatch
            irqPending = true
        } else {
            irqCounter++
        }
    }

    override fun isIrqPending(): Boolean = irqPending

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) return chrMemory.read(a)
        val bank = chrBanks[a shr 10]
        return chrRom[(bank * 0x0400 + (a and 0x03FF)) % chrRom.size]
    }

    override fun ppuWrite(address: Int, value: Byte) {
        if (chrRom.isEmpty()) chrMemory.write(address and 0x1FFF, value)
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return when (mirroringMode) {
            0 -> Mapper.MirroringMode.VERTICAL
            1 -> Mapper.MirroringMode.HORIZONTAL
            2 -> Mapper.MirroringMode.ONE_SCREEN_LOWER
            3 -> Mapper.MirroringMode.ONE_SCREEN_UPPER
            else -> when (gamePak.header.mirroring) {
                Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
                Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
            }
        }
    }

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prg0)
        out.writeInt(prg1)
        out.writeBoolean(prgSwapMode)
        for (b in chrBanks) out.writeInt(b)
        out.write(prgRam)
        out.writeBoolean(wramEnabled)
        out.writeInt(mirroringMode)
        out.writeInt(irqLatch)
        out.writeInt(irqCounter)
        out.writeInt(irqPrescaler)
        out.writeBoolean(irqModeCycle)
        out.writeBoolean(irqEnabled)
        out.writeBoolean(irqEnableAfterAck)
        out.writeBoolean(irqPending)
        chrMemory.serialize(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prg0 = input.readInt()
        prg1 = input.readInt()
        prgSwapMode = input.readBoolean()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        input.readFully(prgRam)
        wramEnabled = input.readBoolean()
        mirroringMode = input.readInt()
        irqLatch = input.readInt()
        irqCounter = input.readInt()
        irqPrescaler = input.readInt()
        irqModeCycle = input.readBoolean()
        irqEnabled = input.readBoolean()
        irqEnableAfterAck = input.readBoolean()
        irqPending = input.readBoolean()
        chrMemory.deserialize(input)
    }

    protected abstract val mapperId: Int

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = mapperId,
            type = "Konami VRC4",
            banks = mapOf(
                "prg0" to prg0,
                "prg1" to prg1,
                "chr0" to chrBanks[0],
                "chr1" to chrBanks[1],
                "chr2" to chrBanks[2],
                "chr3" to chrBanks[3],
                "chr4" to chrBanks[4],
                "chr5" to chrBanks[5],
                "chr6" to chrBanks[6],
                "chr7" to chrBanks[7]
            ),
            registers = mapOf(
                "prgSwapMode" to if (prgSwapMode) 1 else 0,
                "wramEnabled" to if (wramEnabled) 1 else 0,
                "mirroring" to mirroringMode
            ),
            irqState = mapOf(
                "irqLatch" to irqLatch,
                "irqCounter" to irqCounter,
                "irqPrescaler" to irqPrescaler,
                "irqModeCycle" to if (irqModeCycle) 1 else 0,
                "irqEnabled" to if (irqEnabled) 1 else 0,
                "irqEnableAfterAck" to if (irqEnableAfterAck) 1 else 0,
                "irqPending" to if (irqPending) 1 else 0
            ),
            chrRam = chrMemory.snapshotBytes(),
            prgRam = prgRam.copyOf()
        )
    }
}
