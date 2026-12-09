package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper3BusConflictTest {

    private fun newMapper(romByte: Byte, writeAddr: Int = 0x8000, prgKb: Int = 32): Mapper3 {
        val pak = testGamePak {
            mapper = 3
            this.prgKb = prgKb
            chrKb = 32
            fillPrg(0xFF.toByte())
            val offset = (writeAddr - 0x8000) and 0x7FFF
            prg[offset] = romByte
        }
        return pak.createMapper() as Mapper3
    }

    @Test
    fun `write value is ANDed with PRG byte at write address`() {
        val mapper = newMapper(romByte = 0x0F.toByte())

        mapper.cpuWrite(0x8000, 0xFF.toSignedByte())

        assertThat(mapper.snapshot().banks["chr"], equalTo(0x0F and 0x03))
    }

    @Test
    fun `write value with no common bits is masked to zero`() {
        val mapper = newMapper(romByte = 0x0F.toByte())

        mapper.cpuWrite(0x8000, 0xF0.toSignedByte())

        assertThat(mapper.snapshot().banks["chr"], equalTo(0))
    }

    @Test
    fun `write value that matches PRG byte is unchanged`() {
        val mapper = newMapper(romByte = 0x42.toByte())

        mapper.cpuWrite(0x8000, 0x42.toSignedByte())

        assertThat(mapper.snapshot().banks["chr"], equalTo(0x42 and 0x03))
    }

    @Test
    fun `16KB PRG mirrors the conflict at C000-FFFF (issue 231)`() {
        val pak = testGamePak {
            mapper = 3
            prgKb = 16
            chrKb = 8
            fillPrg(0xFF.toByte())
            prg[0] = 0x0F.toByte()
        }
        val mapper = pak.createMapper() as Mapper3

        mapper.cpuWrite(0xC000, 0xFF.toSignedByte())

        assertThat(mapper.snapshot().banks["chr"], equalTo(3))
    }

    @Test
    fun `non-stamp address writes bypass the conflict`() {
        val mapper = newMapper(romByte = 0x0F.toByte(), writeAddr = 0x8010)

        mapper.cpuWrite(0x8010, 0xFF.toSignedByte())

        assertThat(mapper.snapshot().banks["chr"], equalTo(3))
    }
}
