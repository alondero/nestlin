package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper2BusConflictTest {

    private fun newMapper(romByte: Byte, writeAddr: Int = 0x8000): Mapper2 {
        val pak = testGamePak {
            mapper = 2
            prgKb = 32
            chrKb = 0
            fillPrg(0xFF.toByte())
            val bankOffset = 0x4000 + ((writeAddr - 0x8000) and 0x3FFF)
            prg[bankOffset] = romByte
        }
        return pak.createMapper() as Mapper2
    }

    @Test
    fun `write value is ANDed with PRG byte at write address`() {
        val mapper = newMapper(romByte = 0x0F.toByte())

        mapper.cpuWrite(0x8000, 0xFF.toSignedByte())

        assertThat(mapper.snapshot().banks["prgBank"], equalTo(0x0F))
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

        assertThat(mapper.snapshot().banks["prgBank"], equalTo(0x42))
    }

    @Test
    fun `CHR bank field inherits the masked value`() {
        val mapper = newMapper(romByte = 0x0F.toByte())

        mapper.cpuWrite(0x8000, 0xFF.toSignedByte())

        assertThat(mapper.snapshot().banks["chrBank"], equalTo(1))
    }

    @Test
    fun `C000 window reads at fixed bank for bus-conflict calculation`() {
        val pak = testGamePak {
            mapper = 2
            prgKb = 32
            chrKb = 0
            fillPrg(0xFF.toByte())
            prg[0x4000] = 0xF0.toByte()
        }
        val mapper = pak.createMapper() as Mapper2

        mapper.cpuWrite(0xC000, 0x33.toSignedByte())

        assertThat(mapper.snapshot().banks["prgBank"], equalTo(0x30))
    }

    @Test
    fun `non-stamp address writes bypass the conflict`() {
        val pak = testGamePak {
            mapper = 2
            prgKb = 32
            chrKb = 0
            fillPrg(0xFF.toByte())
        }
        val mapper = pak.createMapper() as Mapper2

        mapper.cpuWrite(0x8010, 0xFF.toSignedByte())

        assertThat(mapper.snapshot().banks["prgBank"], equalTo(0xFF))
    }
}
