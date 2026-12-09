package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Vrc4VariantDecodeTest {

    private fun createTestGamePak(mapperNumber: Int): GamePak {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = 4.toByte()
        header[5] = 1.toByte()
        header[6] = (((mapperNumber and 0x0F) shl 4)).toByte()
        header[7] = (mapperNumber and 0xF0).toByte()
        val prg = ByteArray(0x10000) { ((it / 0x2000) and 0xFF).toByte() }
        val chr = ByteArray(0x2000) { ((it / 0x400) and 0xFF).toByte() }
        return GamePak(header + prg + chr)
    }

    private fun assertMirroringWrite(mapper: Mapper, sub0Offset: Int, value: Int, expected: Mapper.MirroringMode) {
        mapper.cpuWrite(0x9000 + sub0Offset, value.toSignedByte())
        assertThat(mapper.currentMirroring(), equalTo(expected))
    }


    @Test
    fun `mapper 21 VRC4a decodes sub 0 at A1=0, A2=0`() {
        val mapper = Mapper21(createTestGamePak(21))
        assertMirroringWrite(mapper, sub0Offset = 0x00, value = 0x02, expected = Mapper.MirroringMode.ONE_SCREEN_LOWER)
    }

    @Test
    fun `mapper 21 VRC4a decodes sub 2 at A2=1 (address 9004)`() {
        val mapper = Mapper21(createTestGamePak(21))
        mapper.cpuWrite(0x9004, 0x01.toSignedByte())
        mapper.cpuWrite(0x6000, 0x42.toSignedByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
    }

    @Test
    fun `mapper 21 VRC4c decodes sub 2 at A7=1 (address 9080)`() {
        val mapper = Mapper21(createTestGamePak(21))
        mapper.cpuWrite(0x9080, 0x01.toSignedByte())
        mapper.cpuWrite(0x6000, 0x99.toSignedByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x99))
    }


    @Test
    fun `mapper 23 VRC4f decodes sub 1 at A0=1 (address 9001)`() {
        val mapper = Mapper23(createTestGamePak(23))
        assertMirroringWrite(mapper, sub0Offset = 0x01, value = 0x03, expected = Mapper.MirroringMode.ONE_SCREEN_UPPER)
    }

    @Test
    fun `mapper 23 VRC4f decodes sub 2 at A1=1 (address 9002)`() {
        val mapper = Mapper23(createTestGamePak(23))
        mapper.cpuWrite(0x9002, 0x01.toSignedByte())
        mapper.cpuWrite(0x6000, 0x42.toSignedByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
    }

    @Test
    fun `mapper 23 VRC4e decodes sub 2 at A3=1 (address 9008)`() {
        val mapper = Mapper23(createTestGamePak(23))
        mapper.cpuWrite(0x9008, 0x01.toSignedByte())
        mapper.cpuWrite(0x6000, 0x77.toSignedByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x77))
    }


    @Test
    fun `mapper 25 VRC4b decodes sub 1 at A1=1 (address 9002)`() {
        val mapper = Mapper25(createTestGamePak(25))
        assertMirroringWrite(mapper, sub0Offset = 0x02, value = 0x02, expected = Mapper.MirroringMode.ONE_SCREEN_LOWER)
    }

    @Test
    fun `mapper 25 VRC4b decodes sub 2 at A0=1 (address 9001)`() {
        val mapper = Mapper25(createTestGamePak(25))
        mapper.cpuWrite(0x9001, 0x01.toSignedByte())
        mapper.cpuWrite(0x6000, 0x42.toSignedByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
    }

    @Test
    fun `mapper 25 VRC4d decodes sub 2 at A2=1 (address 9004)`() {
        val mapper = Mapper25(createTestGamePak(25))
        mapper.cpuWrite(0x9004, 0x01.toSignedByte())
        mapper.cpuWrite(0x6000, 0x77.toSignedByte())
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x77))
    }

    @Test
    fun `mapper 25 VRC4d decodes sub 1 at A3=1 (address 9008)`() {
        val mapper = Mapper25(createTestGamePak(25))
        assertMirroringWrite(mapper, sub0Offset = 0x08, value = 0x03, expected = Mapper.MirroringMode.ONE_SCREEN_UPPER)
    }
}
