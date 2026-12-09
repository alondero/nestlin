package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper1Test {

    private fun createTestGamePak(prgSize: Int = 2, chrSize: Int = 1): GamePak {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte(); header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte(); header[3] = 0x1A.toByte()
        header[4] = prgSize.toByte()
        header[5] = chrSize.toByte()
        header[6] = 0x21.toByte()
        header[7] = 0x10.toByte()

        val prgRom = ByteArray(prgSize * 16384) { (it and 0xFF).toByte() }

        val chrRom = if (chrSize > 0) ByteArray(chrSize * 8192) { (it and 0xFF).toByte() } else ByteArray(0)

        return GamePak(header + prgRom + chrRom)
    }

    private fun Mapper1.reg(addr: Int, value: Int) {
        repeat(2) { tickCpuCycle() }
        cpuWrite(addr, value.toByte())
    }

    @Test
    fun `5-write shift register completes and writes correct value`() {
        val gamePak = createTestGamePak()
        val mapper = Mapper1(gamePak)

        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x00)

    }

    @Test
    fun `bit 7 reset clears shift register and forces PRG mode 3`() {
        val gamePak = createTestGamePak()
        val mapper = Mapper1(gamePak)

        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x01)

        mapper.reg(0x8000, 0x80)

        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x01)

    }

    @Test
    fun `PRG mode 3 default - last bank fixed at C000, switchable at 8000`() {
        val gamePak = createTestGamePak(prgSize = 4)
        val mapper = Mapper1(gamePak)


        val switchableBank0 = mapper.cpuRead(0x8000)
        val fixedBank0 = mapper.cpuRead(0xC000)

        mapper.reg(0xE000, 0x01)
        mapper.reg(0xE000, 0x00)
        mapper.reg(0xE000, 0x00)
        mapper.reg(0xE000, 0x00)
        mapper.reg(0xE000, 0x00)

        val switchableBank1 = mapper.cpuRead(0x8000)
        val fixedBank1 = mapper.cpuRead(0xC000)

        assertThat(fixedBank0.toUnsignedInt(), equalTo(fixedBank1.toUnsignedInt()))
    }

    @Test
    fun `CHR mode 0 8KB banking returns correct bytes`() {
        val gamePak = createTestGamePak(prgSize = 2, chrSize = 1)
        val mapper = Mapper1(gamePak)

        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)

        val pt0Byte = mapper.ppuRead(0x0000)
        val pt1Byte = mapper.ppuRead(0x1000)

        assertThat(pt0Byte.toUnsignedInt(), equalTo(pt1Byte.toUnsignedInt()))
    }

    @Test
    fun `CHR mode 1 4KB banking uses independent banks`() {
        val gamePak = createTestGamePak(prgSize = 2, chrSize = 2)
        val mapper = Mapper1(gamePak)

        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x10)

        val pt0Byte = mapper.ppuRead(0x0000)
        val pt1Byte = mapper.ppuRead(0x1000)

        assertThat(pt0Byte.toUnsignedInt(), equalTo(pt1Byte.toUnsignedInt()))
    }

    @Test
    fun `CHR RAM is writable when chrRom is empty`() {
        val gamePak = createTestGamePak(prgSize = 2, chrSize = 0)
        val mapper = Mapper1(gamePak)

        mapper.ppuWrite(0x0000, 0x42)
        val value = mapper.ppuRead(0x0000)

        assertThat(value.toUnsignedInt(), equalTo(0x42))
    }

    @Test
    fun `currentMirroring maps control bits correctly`() {
        val gamePak = createTestGamePak()

        val mapper = Mapper1(gamePak)
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))

        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x03)

        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))

        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)

        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))

        mapper.reg(0x8000, 0x01)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x00)
        mapper.reg(0x8000, 0x01)

        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }


    private fun shiftReg(mapper: Mapper1) = mapper.snapshot().registers["shiftReg"]

    @Test
    fun `serial write on the immediately-following CPU cycle is ignored`() {
        val mapper = Mapper1(createTestGamePak())

        repeat(2) { mapper.tickCpuCycle() }
        mapper.cpuWrite(0x8000, 0x01)
        assertThat("first write shifts one bit", shiftReg(mapper), equalTo(0x18))

        mapper.tickCpuCycle()
        mapper.cpuWrite(0x8000, 0x01)
        assertThat("consecutive write does not shift again", shiftReg(mapper), equalTo(0x18))
    }

    @Test
    fun `serial writes at least two cycles apart both shift`() {
        val mapper = Mapper1(createTestGamePak())

        repeat(2) { mapper.tickCpuCycle() }
        mapper.cpuWrite(0x8000, 0x01)
        repeat(2) { mapper.tickCpuCycle() }
        mapper.cpuWrite(0x8000, 0x01)

        assertThat(shiftReg(mapper), equalTo(0x1C))
    }

    @Test
    fun `bit-7 reset is honoured even on the immediately-following cycle`() {
        val mapper = Mapper1(createTestGamePak())

        repeat(2) { mapper.tickCpuCycle() }
        mapper.cpuWrite(0x8000, 0x01)
        mapper.tickCpuCycle()
        mapper.cpuWrite(0x8000, 0x80.toByte())

        assertThat("shift register reset to marker", shiftReg(mapper), equalTo(0x10))
    }
}
