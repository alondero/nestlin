package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.apu.ExpansionAudioChannel
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

class Namco163Audio : ExpansionAudioChannel {

    private val internalRam = ByteArray(0x80)

    private val channelOutput = IntArray(8)

    private var ramPosition = 0

    private var autoIncrement = false

    private var updateCounter = 0

    private var currentChannel = 7

    private var disableSound = false


    fun writeDataPort(value: Byte) {
        internalRam[ramPosition] = value
        if (autoIncrement) ramPosition = (ramPosition + 1) and 0x7F
    }

    fun readDataPort(): Byte {
        val v = internalRam[ramPosition]
        if (autoIncrement) ramPosition = (ramPosition + 1) and 0x7F
        return v
    }

    fun writeAddressPort(value: Int) {
        ramPosition = value and 0x7F
        autoIncrement = (value and 0x80) != 0
    }

    fun writeSoundEnable(value: Int) {
        disableSound = (value and 0x40) != 0
    }

    fun getInternalRam(): ByteArray = internalRam
    fun setInternalRam(ram: ByteArray) {
        require(ram.size == 0x80) { "N163 internal RAM must be 128 bytes, got ${ram.size}" }
        System.arraycopy(ram, 0, internalRam, 0, 0x80)
    }

    fun debugChannelOutput(): IntArray = channelOutput.copyOf()


    private fun frequency(channel: Int): Int {
        val base = 0x40 + channel * 8
        return (internalRam[base].toUnsignedInt()) or
            (internalRam[base + 2].toUnsignedInt() shl 8) or
            ((internalRam[base + 4].toUnsignedInt() and 0x03) shl 16)
    }

    private fun phase(channel: Int): Int {
        val base = 0x40 + channel * 8
        return (internalRam[base + 1].toUnsignedInt()) or
            (internalRam[base + 3].toUnsignedInt() shl 8) or
            (internalRam[base + 5].toUnsignedInt() shl 16)
    }

    private fun setPhase(channel: Int, phase: Int) {
        val base = 0x40 + channel * 8
        internalRam[base + 1] = (phase and 0xFF).toByte()
        internalRam[base + 3] = ((phase ushr 8) and 0xFF).toByte()
        internalRam[base + 5] = ((phase ushr 16) and 0xFF).toByte()
    }

    private fun waveAddress(channel: Int): Int =
        internalRam[0x40 + channel * 8 + 6].toUnsignedInt()

    private fun waveLength(channel: Int): Int {
        val raw = internalRam[0x40 + channel * 8 + 4].toUnsignedInt()
        return 256 - (raw and 0xFC)
    }

    private fun volume(channel: Int): Int =
        internalRam[0x40 + channel * 8 + 7].toUnsignedInt() and 0x0F

    private fun activeChannelCount(): Int =
        (internalRam[0x7F].toUnsignedInt() ushr 4) and 0x07


    private fun updateChannel(channel: Int) {
        val freq = frequency(channel)
        val currentPhase = phase(channel)
        val length = waveLength(channel)
        val offset = waveAddress(channel)
        val vol = volume(channel)

        val samplePos = ((currentPhase ushr 16) + offset) and 0xFF
        val rawNibble = if ((samplePos and 0x01) != 0) {
            (internalRam[samplePos ushr 1].toUnsignedInt() ushr 4) and 0x0F
        } else {
            internalRam[samplePos ushr 1].toUnsignedInt() and 0x0F
        }
        val signedSample = rawNibble - 8
        channelOutput[channel] = signedSample * vol

        val advanced = (currentPhase + freq) % (length shl 16)
        setPhase(channel, advanced)
    }


    override fun tick(cycles: Int) {
        if (disableSound) return
        var remaining = cycles
        while (remaining > 0) {
            val step = minOf(15 - updateCounter, remaining)
            updateCounter += step
            remaining -= step
            if (updateCounter >= 15) {
                updateCounter = 0
                updateChannel(currentChannel)
                val low = 7 - activeChannelCount()
                currentChannel = if (currentChannel <= low) 7 else currentChannel - 1
            }
        }
    }

    override fun currentSample(): Float {
        val n = activeChannelCount() + 1
        var sum = 0
        for (i in (7 - activeChannelCount())..7) {
            sum += channelOutput[i]
        }
        val avg = sum.toFloat() / n
        return avg / 120.0f
    }


    fun saveState(out: DataOutput) {
        out.write(internalRam)
        for (o in channelOutput) out.writeInt(o)
        out.writeInt(ramPosition)
        out.writeBoolean(autoIncrement)
        out.writeInt(updateCounter)
        out.writeInt(currentChannel)
        out.writeBoolean(disableSound)
    }

    fun loadState(input: DataInput) {
        input.readFully(internalRam)
        for (i in channelOutput.indices) channelOutput[i] = input.readInt()
        ramPosition = input.readInt()
        autoIncrement = input.readBoolean()
        updateCounter = input.readInt()
        currentChannel = input.readInt()
        disableSound = input.readBoolean()
    }
}
