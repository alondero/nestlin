package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.apu.ExpansionAudioChannel
import com.github.alondero.nestlin.isBitSet
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

abstract class Vrc6(protected val gamePak: GamePak) : Mapper {

    protected val programRom: ByteArray = gamePak.programRom
    protected val chrRom: ByteArray = gamePak.chrRom
    protected val chrMemory: ChrMemory = ChrMemory.default(chrRom)

    private val prg16BankCount = (programRom.size / 0x4000).coerceAtLeast(1)
    private val prg8BankCount = (programRom.size / 0x2000).coerceAtLeast(1)

    private val prgRam = ByteArray(0x2000)
    private var wramEnabled = false
    override var batteryDirty: Boolean = false
    override fun batteryBackedRam(): ByteArray? = prgRam

    private var prg16Bank = 0
    private var prg8Bank = 0

    protected val chrBanks = IntArray(8)

    private var b003 = 0

    override var dataBus: Byte = 0

    private var irqLatch = 0
    private var irqCounter = 0
    private var irqPrescaler = 341
    private var irqModeCycle = false
    private var irqEnabled = false
    private var irqEnableAfterAck = false
    private var irqPending = false

    val pulse1 = Vrc6Pulse()
    val pulse2 = Vrc6Pulse()
    val saw = Vrc6Saw()
    private val freqControl = Vrc6FrequencyControl()

    override fun expansionAudioChannels(): List<ExpansionAudioChannel> = listOf(pulse1, pulse2, saw)

    protected abstract fun decodeSubRegister(address: Int): Int

    override fun cpuRead(address: Int): Byte {
        return when {
            address in 0x6000..0x7FFF -> {
                if (wramEnabled) prgRam[address - 0x6000] else dataBus
            }
            address in 0x8000..0xBFFF -> {
                val offset = (prg16Bank % prg16BankCount) * 0x4000 + (address - 0x8000)
                programRom[offset % programRom.size]
            }
            address in 0xC000..0xDFFF -> {
                val offset = (prg8Bank % prg8BankCount) * 0x2000 + (address - 0xC000)
                programRom[offset % programRom.size]
            }
            address in 0xE000..0xFFFF -> {
                val last = (prg8BankCount - 1).coerceAtLeast(0)
                val offset = last * 0x2000 + (address - 0xE000)
                programRom[offset % programRom.size]
            }
            else -> dataBus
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
            0x8000 -> prg16Bank = v and 0x0F
            0x9000 -> write9(sub, value)
            0xA000 -> writeA(sub, value)
            0xB000 -> writeB(sub, value)
            0xC000 -> prg8Bank = v and 0x1F
            0xD000 -> chrBanks[sub] = v
            0xE000 -> chrBanks[4 + sub] = v
            0xF000 -> writeIrq(sub, v)
        }
    }

    private fun write9(sub: Int, value: Byte) {
        when (sub) {
            0 -> pulse1.write4000(value)
            1 -> pulse1.write4001(value)
            2 -> pulse1.write4002(value)
            3 -> {
                freqControl.write9003(value)
                applyFreqControlToChannels()
            }
        }
    }

    private fun writeA(sub: Int, value: Byte) {
        when (sub) {
            0 -> pulse2.write4000(value)
            1 -> pulse2.write4001(value)
            2 -> pulse2.write4002(value)
        }
    }

    private fun writeB(sub: Int, value: Byte) {
        when (sub) {
            0 -> saw.writeB000(value)
            1 -> saw.writeB001(value)
            2 -> saw.writeB002(value)
            3 -> {
                b003 = value.toUnsignedInt()
                wramEnabled = (b003 and 0x80) != 0
                val ppuMode = b003 and 0x03
                if (ppuMode != 0) {
                    System.err.println(
                        "VRC6: \$B003 wrote PPU mode $ppuMode (only mode 0 implemented); " +
                            "tile/nametable mapping may diverge."
                    )
                }
            }
        }
    }

    private fun writeIrq(sub: Int, v: Int) {
        when (sub) {
            0 -> irqLatch = v and 0xFF
            1 -> {
                irqEnableAfterAck = (v and 0x01) != 0
                irqEnabled = (v and 0x02) != 0
                irqModeCycle = (v and 0x04) != 0
                irqPending = false
                if (irqEnabled) {
                    irqCounter = irqLatch
                    irqPrescaler = 341
                }
            }
            2 -> {
                irqPending = false
                irqEnabled = irqEnableAfterAck
            }
        }
    }

    private fun applyFreqControlToChannels() {
        pulse1.halt = freqControl.halt
        pulse2.halt = freqControl.halt
        saw.halt = freqControl.halt
        pulse1.periodShift = freqControl.periodShift
        pulse2.periodShift = freqControl.periodShift
        saw.periodShift = freqControl.periodShift
    }

    override fun tickCpuCycle() {
        if (irqEnabled) {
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
        pulse1.tick(1)
        pulse2.tick(1)
        saw.tick(1)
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
    override fun acknowledgeIrq() {  }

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
        return when ((b003 shr 2) and 0x03) {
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

    protected abstract val mapperId: Int

    override fun snapshot(): MapperStateSnapshot {
        return MapperStateSnapshot(
            mapperId = mapperId,
            type = "Konami VRC6",
            banks = mapOf(
                "prg16" to prg16Bank,
                "prg8" to prg8Bank,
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
                "wramEnabled" to if (wramEnabled) 1 else 0,
                "b003" to b003,
                "freqHalt" to if (freqControl.halt) 1 else 0,
                "freqShift" to freqControl.periodShift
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

    override val saveStateVersion: Int = 2

    override fun saveState(out: DataOutput) {
        super.saveState(out)
        out.writeInt(prg16Bank)
        out.writeInt(prg8Bank)
        for (b in chrBanks) out.writeInt(b)
        out.write(prgRam)
        out.writeBoolean(wramEnabled)
        out.writeInt(b003)
        out.writeInt(irqLatch)
        out.writeInt(irqCounter)
        out.writeInt(irqPrescaler)
        out.writeBoolean(irqModeCycle)
        out.writeBoolean(irqEnabled)
        out.writeBoolean(irqEnableAfterAck)
        out.writeBoolean(irqPending)
        chrMemory.serialize(out)
        pulse1.saveState(out)
        pulse2.saveState(out)
        saw.saveState(out)
        freqControl.saveState(out)
    }

    override fun loadState(input: DataInput) {
        super.loadState(input)
        prg16Bank = input.readInt()
        prg8Bank = input.readInt()
        for (i in chrBanks.indices) chrBanks[i] = input.readInt()
        input.readFully(prgRam)
        wramEnabled = input.readBoolean()
        b003 = input.readInt()
        irqLatch = input.readInt()
        irqCounter = input.readInt()
        irqPrescaler = input.readInt()
        irqModeCycle = input.readBoolean()
        irqEnabled = input.readBoolean()
        irqEnableAfterAck = input.readBoolean()
        irqPending = input.readBoolean()
        chrMemory.deserialize(input)
        pulse1.loadState(input)
        pulse2.loadState(input)
        saw.loadState(input)
        freqControl.loadState(input)
        applyFreqControlToChannels()
    }
}
