package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.testGamePak
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper7Test {

    private fun newMapper7(prgKb: Int = 256): Mapper7 {
        val pak = testGamePak {
            mapper = 7
            this.prgKb = prgKb
            chrKb = 0
            fillPrg(0xFF.toByte())
            stampPrgBanks(windowKb = 32)
        }
        return pak.createMapper() as Mapper7
    }

    @Test
    fun `mapper 7 is selected for header mapper 7`() {
        assertThat(newMapper7() is Mapper7, equalTo(true))
    }

    @Test
    fun `PRG bank select uses bits 0-2`() {
        val m = newMapper7()
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        m.cpuWrite(0x8010, 0x03.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        m.cpuWrite(0x8010, 0x07.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `default mirroring is single-screen lower`() {
        assertThat(newMapper7().currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
    }

    @Test
    fun `bit 4 set selects single-screen upper`() {
        val m = newMapper7()
        m.cpuWrite(0x8010, 0x10.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }

    @Test
    fun `bit 4 clear selects single-screen lower`() {
        val m = newMapper7()
        m.cpuWrite(0x8010, 0x10.toSignedByte())
        m.cpuWrite(0x8010, 0x00.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
    }

    @Test
    fun `bit 3 set with bit 4 clear stays single-screen lower`() {
        val m = newMapper7()
        m.cpuWrite(0x8010, 0x08.toSignedByte())
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
    }

    @Test
    fun `bank and mirroring decode from independent bit fields`() {
        val m = newMapper7()
        m.cpuWrite(0x8010, 0x1F.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(7))
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }
}
