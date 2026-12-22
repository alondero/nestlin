package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.apu.ExpansionAudioChannel
import java.io.DataInput
import java.io.DataOutput

interface Mapper {
    fun cpuRead(address: Int): Byte
    fun cpuWrite(address: Int, value: Byte)

    fun cpuPeek(address: Int): Byte = cpuRead(address)
    fun ppuRead(address: Int): Byte
    fun ppuWrite(address: Int, value: Byte)
    fun currentMirroring(): MirroringMode

    fun readNametableOverride(address: Int): Byte? = null

    fun writeNametableOverride(address: Int, value: Byte): Boolean = false

    var dataBus: Byte
        get() = 0
        set(_) {}

    fun notifyA12Edge(rising: Boolean) {}
    fun acknowledgeIrq() {}
    fun isIrqPending(): Boolean = false

    fun tickCpuCycle() {}

    fun bankWindows(): BankWindows? = null

    fun expansionAudioChannels(): List<ExpansionAudioChannel> = emptyList()

    fun snapshot(): MapperStateSnapshot? = null

    val saveStateVersion: Int get() = 1

    fun saveState(out: DataOutput) {
        out.writeByte(saveStateVersion)
    }

    fun loadState(input: DataInput) {
        val version = input.readUnsignedByte().toInt()
        if (version != saveStateVersion) {
            throw SaveState.IncompatibleSaveStateException(
                "${this::class.simpleName} save state version $version not supported " +
                "(expected $saveStateVersion)"
            )
        }
    }

    fun batteryBackedRam(): ByteArray? = null

    var batteryDirty: Boolean
        get() = false
        set(_) {}

    enum class MirroringMode {
        HORIZONTAL,
        VERTICAL,
        ONE_SCREEN_LOWER,
        ONE_SCREEN_UPPER,
        FOUR_SCREEN
    }
}
