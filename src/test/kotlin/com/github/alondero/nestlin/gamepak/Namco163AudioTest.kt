package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import kotlin.math.abs

class Namco163AudioTest {

    private fun b(i: Int): Byte = i.toByte()


    @Test
    fun `address port sets the cursor and a data port write goes there`() {
        val a = Namco163Audio()
        a.writeAddressPort(0x40)
        a.writeDataPort(b(0x12))
        a.writeAddressPort(0x40)
        assertThat("RAM[0x40]", a.readDataPort().toUnsignedInt(), equalTo(0x12))
    }

    @Test
    fun `address port bit 7 enables auto-increment on data port access`() {
        val a = Namco163Audio()
        a.writeAddressPort(0x40 or 0x80)
        a.writeDataPort(b(0xAA))
        a.writeDataPort(b(0xBB))
        a.writeDataPort(b(0xCC))
        a.writeAddressPort(0x40)
        assertThat("byte 0x40", a.readDataPort().toUnsignedInt(), equalTo(0xAA))
        a.writeAddressPort(0x41)
        assertThat("byte 0x41", a.readDataPort().toUnsignedInt(), equalTo(0xBB))
        a.writeAddressPort(0x42)
        assertThat("byte 0x42", a.readDataPort().toUnsignedInt(), equalTo(0xCC))
    }

    @Test
    fun `address port cursor wraps at 128 bytes on auto-increment`() {
        val a = Namco163Audio()
        a.writeAddressPort(0x7F or 0x80)
        a.writeDataPort(b(0xEE))
        a.writeDataPort(b(0xFF))
        a.writeAddressPort(0x00)
        assertThat("wrapped write went to 0x00", a.readDataPort().toUnsignedInt(), equalTo(0xFF))
        a.writeAddressPort(0x7F)
        assertThat("byte 0x7E untouched", a.readDataPort().toUnsignedInt(), equalTo(0xEE))
    }


    @Test
    fun `sound enable bit 6 of 0x40 disables the audio, 0x00 enables`() {
        val a = Namco163Audio()
        seedChannel(a, channel = 7, activeChannels = 1,
            freqLow = 0, freqMid = 0, freqHigh = 0, lengthRaw = 0x00,
            phaseLow = 0, phaseMid = 0, phaseHigh = 0,
            waveAddress = 0, volume = 15, sampleByte = 0xFF.toByte())
        a.writeSoundEnable(0x40)
        repeat(15) { a.tick(1) }
        assertThat("disabled audio outputs 0", a.currentSample(), equalTo(0.0f))

        a.writeSoundEnable(0x00)
        repeat(15) { a.tick(1) }
        assertThat("re-enabled audio produces non-zero output",
            abs(a.currentSample()) > 0.0f, equalTo(true))
    }


    @Test
    fun `wave length 256 (lengthRaw 0x00) wraps phase at 24 bits naturally`() {
        val a = Namco163Audio()
        seedChannel(a, channel = 7, activeChannels = 1,
            freqLow = 0, freqMid = 0, freqHigh = 0, lengthRaw = 0x00,
            phaseLow = 0, phaseMid = 0, phaseHigh = 0,
            waveAddress = 0, volume = 15, sampleByte = 0x77)
        repeat(15) { a.tick(1) }
        assertThat("single-channel output with sample=7, vol=15",
            a.currentSample(), equalTo(-15.0f / 2.0f / 120.0f))
    }

    @Test
    fun `wave length 4 (lengthRaw 0xFC) restricts the sample read to 4 entries`() {
        val a = Namco163Audio()
        seedChannel(a, channel = 7, activeChannels = 0,
            freqLow = 0, freqMid = 0, freqHigh = 1, lengthRaw = 0xFC,
            phaseLow = 0, phaseMid = 0, phaseHigh = 0,
            waveAddress = 0, volume = 15,
            sampleByte = (0xB0 or 0x0A).toByte())
        a.writeAddressPort(0x00 or 0x80)
        a.writeDataPort((0xB0 or 0x0A).toByte())
        a.writeDataPort((0xD0 or 0x0C).toByte())
        repeat(15) { a.tick(1) }
        assertThat("first read at pos 0 = 0xA → +30",
            a.currentSample(), equalTo(30.0f / 1.0f / 120.0f))

        repeat(15) { a.tick(1) }
        assertThat("second read at pos 1 = 0xB → +45",
            a.currentSample(), equalTo(45.0f / 1.0f / 120.0f))

        repeat(15) { a.tick(1) }
        assertThat("third read at pos 2 = 0xC → +60",
            a.currentSample(), equalTo(60.0f / 1.0f / 120.0f))

        repeat(15) { a.tick(1) }
        assertThat("fourth read at pos 3 = 0xD → +75",
            a.currentSample(), equalTo(75.0f / 1.0f / 120.0f))

        repeat(15) { a.tick(1) }
        assertThat("after wrap: pos 0 again → +30",
            a.currentSample(), equalTo(30.0f / 1.0f / 120.0f))
    }


    @Test
    fun `tick 15 cycles updates exactly one channel`() {
        val a = Namco163Audio()
        seedChannel(a, channel = 7, activeChannels = 1,
            freqLow = 0, freqMid = 0, freqHigh = 0, lengthRaw = 0x00,
            phaseLow = 0, phaseMid = 0, phaseHigh = 0,
            waveAddress = 0, volume = 15, sampleByte = 0x77)
        a.tick(14)
        assertThat("before 15 cycles, output is 0", a.currentSample(), equalTo(0.0f))
        a.tick(1)
        assertThat("after 15 cycles, output reflects the update",
            a.currentSample() < 0.0f, equalTo(true))
    }

    @Test
    fun `tick 120 cycles round-robins through all 8 channels (n=8)`() {
        val a = Namco163Audio()
        for (ch in 0 until 8) {
            seedChannel(a, channel = ch, activeChannels = 8,
                freqLow = 0, freqMid = 0, freqHigh = 0, lengthRaw = 0x00,
                phaseLow = 0, phaseMid = 0, phaseHigh = 0,
                waveAddress = ch * 2, volume = 1,
                sampleByte = ((8 shl 4) or 8).toByte())
        }
        repeat(120) { a.tick(1) }
        assertThat("all 8 channels at sample=8 → output 0",
            a.currentSample(), equalTo(0.0f))
    }


    @Test
    fun `channels update in reverse order 7 then 6 then 5 then 0 then wrap`() {
        val a = Namco163Audio()
        seedChannel(a, channel = 6, activeChannels = 2,
            freqLow = 0, freqMid = 0, freqHigh = 0, lengthRaw = 0x00,
            phaseLow = 0, phaseMid = 0, phaseHigh = 0,
            waveAddress = 2, volume = 1, sampleByte = 0xBB.toByte())
        seedChannel(a, channel = 7, activeChannels = 2,
            freqLow = 0, freqMid = 0, freqHigh = 0, lengthRaw = 0x00,
            phaseLow = 0, phaseMid = 0, phaseHigh = 0,
            waveAddress = 0, volume = 1, sampleByte = 0xAA.toByte())
        repeat(30) { a.tick(1) }
        val afterTwoUpdates = a.currentSample()
        val expected = 5.0f / 3.0f / 120.0f
        assertThat("after 2 updates: avg = (2+3)/3 / 120 (got $afterTwoUpdates, expected $expected)",
            abs(afterTwoUpdates - expected) < 0.0001f, equalTo(true))
    }


    @Test
    fun `save then load restores internal RAM and cursor state`() {
        val a = Namco163Audio()
        a.writeAddressPort(0x45 or 0x80)
        a.writeDataPort(b(0x42))
        a.writeDataPort(b(0x43))
        a.writeAddressPort(0x7F)
        a.writeDataPort(b(0xC0))
        a.writeSoundEnable(0x40)

        val baos = java.io.ByteArrayOutputStream()
        val out = java.io.DataOutputStream(baos)
        a.saveState(out)
        out.flush()

        val a2 = Namco163Audio()
        val inp = java.io.DataInputStream(java.io.ByteArrayInputStream(baos.toByteArray()))
        a2.loadState(inp)

        assertThat("RAM[0x7F] restored", a2.readDataPort().toUnsignedInt(), equalTo(0xC0))
        a2.writeAddressPort(0x45)
        assertThat("RAM[0x45] restored", a2.readDataPort().toUnsignedInt(), equalTo(0x42))
        a2.writeAddressPort(0x46)
        assertThat("RAM[0x46] restored", a2.readDataPort().toUnsignedInt(), equalTo(0x43))
    }


    private fun seedChannel(
        a: Namco163Audio,
        channel: Int,
        activeChannels: Int,
        freqLow: Int, freqMid: Int, freqHigh: Int, lengthRaw: Int,
        phaseLow: Int, phaseMid: Int, phaseHigh: Int,
        waveAddress: Int, volume: Int, sampleByte: Byte
    ) {
        val base = 0x40 + channel * 8
        a.writeAddressPort(base or 0x80)
        a.writeDataPort(b(freqLow))
        a.writeDataPort(b(phaseLow))
        a.writeDataPort(b(freqMid))
        a.writeDataPort(b(phaseMid))
        a.writeDataPort(b((freqHigh and 0x03) or (lengthRaw and 0xFC)))
        a.writeDataPort(b(phaseHigh))
        a.writeDataPort(b(waveAddress))
        if (channel == 7) {
            val v = (volume and 0x0F) or
                ((activeChannels.coerceIn(0, 7) shl 4) and 0x7F)
            a.writeDataPort(b(v))
        } else {
            a.writeDataPort(b(volume and 0x0F))
            a.writeAddressPort(0x7F)
            a.writeDataPort(b((activeChannels.coerceIn(0, 7) shl 4) and 0x7F))
        }
        a.writeAddressPort(waveAddress ushr 1)
        a.writeDataPort(sampleByte)
    }
}
