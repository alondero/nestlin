package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.testGamePak
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper119Test {

    private fun createGamePak(prgKb: Int = 32, chrKb: Int = 8): GamePak =
        testGamePak {
            mapper = 119
            this.prgKb = prgKb
            this.chrKb = chrKb
            stampChrBanks(windowKb = 1)
        }


    @Test
    fun `WRAM disabled by default - reads at 7000 return 0`() {
        val mapper = Mapper119(createGamePak())
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0x71FF).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0x7200).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0x73FF).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `8000 bit 5 enables WRAM - reads return open bus until a write lands`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20)
        mapper.cpuWrite(0xA001, 0x30)
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0))
        mapper.cpuWrite(0x7000, 0x42.toByte())
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0x42))
    }

    @Test
    fun `8000 bit 5 disabled suppresses writes - later enable sees zero`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20)
        mapper.cpuWrite(0xA001, 0x30)
        mapper.cpuWrite(0x7000, 0xAB.toByte())
        mapper.cpuWrite(0x8000, 0x00)
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0))
        mapper.cpuWrite(0x8000, 0x20)
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0xAB))
    }


    @Test
    fun `A001 bank 0 write only - write succeeds, read returns 0`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20)
        mapper.cpuWrite(0xA001, 0x10)
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0))
        mapper.cpuWrite(0x7000, 0x55.toByte())
        mapper.cpuWrite(0xA001, 0x30)
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0x55))
    }

    @Test
    fun `A001 bank 0 read only - read works, write is silently dropped`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20)
        mapper.cpuWrite(0xA001, 0x20)
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0))
        mapper.cpuWrite(0x7000, 0x99.toByte())
        mapper.cpuWrite(0xA001, 0x30)
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `A001 bank 1 R-W independent of bank 0`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20.toByte())
        mapper.cpuWrite(0xA001, 0xC0.toByte())
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0x71FF).toUnsignedInt(), equalTo(0))
        mapper.cpuWrite(0x7200, 0x77.toByte())
        mapper.cpuWrite(0x73FF, 0x88.toByte())
        assertThat(mapper.cpuRead(0x7200).toUnsignedInt(), equalTo(0x77))
        assertThat(mapper.cpuRead(0x73FF).toUnsignedInt(), equalTo(0x88))
    }

    @Test
    fun `A001 controls only the matching 512-byte bank`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20.toByte())
        mapper.cpuWrite(0xA001, 0xF0.toByte())
        for (i in 0..0x1FF) {
            mapper.cpuWrite(0x7000 + i, (i and 0xFF).toByte())
            mapper.cpuWrite(0x7200 + i, ((i xor 0xFF) and 0xFF).toByte())
        }
        assertThat(mapper.cpuRead(0x7000).toUnsignedInt(), equalTo(0x00))
        assertThat(mapper.cpuRead(0x71FF).toUnsignedInt(), equalTo(0xFF))
        assertThat(mapper.cpuRead(0x7200).toUnsignedInt(), equalTo(0xFF))
        assertThat(mapper.cpuRead(0x73FF).toUnsignedInt(), equalTo(0x00))
    }


    @Test
    fun `6000-6FFF reads return 0 - MMC6 has no PRG-RAM there`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20)
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0x6FFF).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `6000-6FFF writes are silently discarded`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x6000, 0x42.toByte())
        mapper.cpuWrite(0x6FFF, 0x43.toByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
        assertThat(mapper.cpuRead(0x6FFF).toUnsignedInt(), equalTo(0))
    }


    @Test
    fun `batteryBackedRam returns null so no sav file is created`() {
        val mapper = Mapper119(createGamePak())
        assertThat(mapper.batteryBackedRam(), equalTo(null))
    }


    @Test
    fun `inherited PRG banking works - R6 swaps with second-to-last in mode 1`() {
        val mapper = Mapper119(createGamePak(prgKb = 128))
        mapper.cpuWrite(0x8000, 0x06)
        mapper.cpuWrite(0x8001, 0x05)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        mapper.cpuWrite(0x8000, 0x46)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `inherited CHR banking works - R0 normal mode maps 2KB at 0000`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x00)
        mapper.cpuWrite(0x8001, 0x02)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(2))
        assertThat(mapper.ppuRead(0x0400).toUnsignedInt(), equalTo(3))
    }

    @Test
    fun `inherited scanline IRQ - latch=2 reload enable fire 3 edges IRQ pending`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0xC000, 2.toByte())
        mapper.cpuWrite(0xC001, 0x00)
        mapper.cpuWrite(0xE001, 0x00)
        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(true)
        mapper.notifyA12Edge(true)
        assertThat(mapper.isIrqPending(), equalTo(true))
        mapper.cpuWrite(0xE000, 0x00)
        assertThat(mapper.isIrqPending(), equalTo(false))
    }


    @Test
    fun `saveState loadState round-trips WRAM and gating`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20.toByte())
        mapper.cpuWrite(0xA001, 0xF0.toByte())
        mapper.cpuWrite(0x7000, 0x11.toByte())
        mapper.cpuWrite(0x73FF, 0x22.toByte())

        val javaIo = java.io.ByteArrayOutputStream()
        val out = java.io.DataOutputStream(javaIo)
        mapper.saveState(out)
        val bytes = javaIo.toByteArray()

        val mapper2 = Mapper119(createGamePak())
        val inp = java.io.DataInputStream(java.io.ByteArrayInputStream(bytes))
        mapper2.loadState(inp)

        assertThat(mapper2.cpuRead(0x7000).toUnsignedInt(), equalTo(0x11))
        assertThat(mapper2.cpuRead(0x73FF).toUnsignedInt(), equalTo(0x22))
    }


    @Test
    fun `snapshot reports mapperId 119 and exposes WRAM control`() {
        val mapper = Mapper119(createGamePak())
        mapper.cpuWrite(0x8000, 0x20.toByte())
        mapper.cpuWrite(0xA001, 0xC0.toByte())
        val snap = mapper.snapshot()
        assertThat(snap.mapperId, equalTo(119))
        assertThat(snap.registers["wrRamEnabled"], equalTo(1))
        assertThat(snap.registers["wrRamControl"], equalTo(0xC0))
        assertThat(snap.type, equalTo("MMC6"))
    }
}