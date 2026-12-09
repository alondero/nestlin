package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper7BusConflictTest {

    private fun newMapper(romByte: Byte, writeAddr: Int = 0x8000, prgKb: Int = 256): Mapper7 {
        val pak = testGamePak {
            mapper = 7
            this.prgKb = prgKb
            chrKb = 0
            fillPrg(0xFF.toByte())
            val offset = (writeAddr - 0x8000) and 0x7FFF
            prg[offset] = romByte
        }
        return pak.createMapper() as Mapper7
    }

    @Test
    fun `write value is ANDed with PRG byte at write address`() {
        val mapper = newMapper(romByte = 0x0F.toByte())

        mapper.cpuWrite(0x8000, 0xFF.toSignedByte())

        assertThat(mapper.snapshot().banks["prgBank"], equalTo(0x0F and 0x07))
    }

    @Test
    fun `write value with no common bits is masked to zero`() {
        val mapper = newMapper(romByte = 0x0F.toByte())

        mapper.cpuWrite(0x8000, 0xF0.toSignedByte())

        assertThat(mapper.snapshot().banks["prgBank"], equalTo(0))
    }

    @Test
    fun `write value that matches PRG byte is unchanged`() {
        val mapper = newMapper(romByte = 0x42.toByte())

        mapper.cpuWrite(0x8000, 0x42.toSignedByte())

        assertThat(mapper.snapshot().banks["prgBank"], equalTo(0x02))
    }

    @Test
    fun `mirroring bit is masked by the PRG byte`() {
        val mapper = newMapper(romByte = 0x0F.toByte())

        mapper.cpuWrite(0x8000, 0x10.toSignedByte())

        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
    }

    @Test
    fun `mirroring bit survives when PRG byte has bit 4 set`() {
        val mapper = newMapper(romByte = 0x1F.toByte())

        mapper.cpuWrite(0x8000, 0x10.toSignedByte())

        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }

    @Test
    fun `non-stamp address writes bypass the conflict`() {
        val pak = testGamePak {
            mapper = 7
            prgKb = 256
            chrKb = 0
            fillPrg(0xFF.toByte())
        }
        val mapper = pak.createMapper() as Mapper7

        mapper.cpuWrite(0x8010, 0xFF.toSignedByte())

        assertThat(mapper.snapshot().banks["prgBank"], equalTo(7))
    }
}
