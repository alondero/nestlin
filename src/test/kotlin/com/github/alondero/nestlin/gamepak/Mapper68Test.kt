package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt
import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class Mapper68Test {

    private fun newMapper68(
        prg16k: Int = 4,
        chr2k: Int = 8,
        batteryFlag: Boolean = false,
    ): Mapper68 {
        val chrSizeKb = (chr2k * 2).coerceAtLeast(8)
        val prgSizeKb = prg16k * 16
        val gamePak = testGamePak {
            mapper = 68
            prgKb = prgSizeKb
            chrKb = chrSizeKb
            battery = batteryFlag
            stampPrgBanks(windowKb = 16)
            stampChrBanks(windowKb = 2)
        }
        return gamePak.createMapper() as Mapper68
    }


    @Test
    fun `createMapper returns Mapper68 for iNES mapper 68`() {
        val mapper = newMapper68()
        assertThat(mapper.snapshot().mapperId, equalTo(68))
        assertThat(mapper.snapshot().type, equalTo("Sunsoft-4"))
    }


    @Test
    fun `power-on state has page 0 fixed to bank 0`() {
        val mapper = newMapper68(prg16k = 8)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `power-on state has page 1 fixed to the last 16KB bank`() {
        val mapper = newMapper68(prg16k = 8)
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `page 1 stays fixed when F000 is written`() {
        val mapper = newMapper68(prg16k = 8)
        mapper.cpuWrite(0xF000, 0x03)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `F000 bits 0-2 select page 0 bank`() {
        val mapper = newMapper68(prg16k = 8)
        for (bank in 0..7) {
            mapper.cpuWrite(0xF000, bank.toByte())
            assertThat("page 0 after writing bank $bank",
                mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(bank))
        }
    }

    @Test
    fun `F000 mirrors within 0xF000 to 0xFFFF`() {
        val mapper = newMapper68(prg16k = 8)
        listOf(0xF000, 0xFABC, 0xFFFF).forEach { addr ->
            mapper.cpuWrite(addr, 0x05)
            assertThat("page 0 after writing to $addr",
                mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        }
    }


    @Test
    fun `F000 bit 3 selects an external PRG bank when PRG is over 8 banks`() {
        val mapper = newMapper68(prg16k = 12)
        mapper.cpuWrite(0xF000, 0x02)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(10))
    }

    @Test
    fun `F000 bit 3 set disables external mode`() {
        val mapper = newMapper68(prg16k = 12)
        mapper.cpuWrite(0xF000, 0x0B)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
    }

    @Test
    fun `external PRG is ignored when PRG has 8 or fewer banks`() {
        val mapper = newMapper68(prg16k = 8)
        mapper.cpuWrite(0xF000, 0x00)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }


    @Test
    fun `8000 selects the 2KB CHR bank at PPU 0000-07FF`() {
        val mapper = newMapper68(chr2k = 16)
        mapper.cpuWrite(0x8000, 0x05.toByte())
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(5))
    }

    @Test
    fun `9000 selects the 2KB CHR bank at PPU 0800-0FFF`() {
        val mapper = newMapper68(chr2k = 16)
        mapper.cpuWrite(0x9000, 0x06)
        assertThat(mapper.ppuRead(0x0800).toUnsignedInt(), equalTo(6))
    }

    @Test
    fun `A000 selects the 2KB CHR bank at PPU 1000-17FF`() {
        val mapper = newMapper68(chr2k = 16)
        mapper.cpuWrite(0xA000, 0x07)
        assertThat(mapper.ppuRead(0x1000).toUnsignedInt(), equalTo(7))
    }

    @Test
    fun `B000 selects the 2KB CHR bank at PPU 1800-1FFF`() {
        val mapper = newMapper68(chr2k = 16)
        mapper.cpuWrite(0xB000, 0x09)
        assertThat(mapper.ppuRead(0x1800).toUnsignedInt(), equalTo(9))
    }

    @Test
    fun `CHR register writes mirror within their 4KB window`() {
        val mapper = newMapper68(chr2k = 16)
        mapper.cpuWrite(0x8123, 0x05)
        assertThat(mapper.ppuRead(0x0000).toUnsignedInt(), equalTo(5))
    }


    @Test
    fun `E000 bit pattern selects each of the four mirroring modes`() {
        val mapper = newMapper68()
        for (mode in 0..3) {
            mapper.cpuWrite(0xE000, mode.toByte())
            val expected = when (mode) {
                0 -> Mapper.MirroringMode.VERTICAL
                1 -> Mapper.MirroringMode.HORIZONTAL
                2 -> Mapper.MirroringMode.ONE_SCREEN_LOWER
                else -> Mapper.MirroringMode.ONE_SCREEN_UPPER
            }
            assertThat("mirroring after E000=$mode",
                mapper.currentMirroring(), equalTo(expected))
        }
    }

    @Test
    fun `E000 only uses bits 0-1 for mirroring`() {
        val mapper = newMapper68()
        mapper.cpuWrite(0xE000, 0xFF.toByte())
        assertThat(mapper.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }


    @Test
    fun `PRG-RAM reads return open bus when F000 bit 4 is clear`() {
        val mapper = newMapper68()
        mapper.dataBus = 0x5A.toByte()
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x5A))
    }

    @Test
    fun `PRG-RAM writes are accepted regardless of F000 bit 4`() {
        val mapper = newMapper68()
        mapper.cpuWrite(0x6000, 0x42.toByte())
        mapper.cpuWrite(0xF000, 0x10)
        assertThat(mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
    }

    @Test
    fun `F000 bit 4 enables PRG-RAM reads`() {
        val mapper = newMapper68()
        mapper.cpuWrite(0x6000, 0x99.toByte())
        assertThat("disabled: open bus",
            mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
        mapper.cpuWrite(0xF000, 0x10)
        assertThat("enabled: returns RAM",
            mapper.cpuRead(0x6000).toUnsignedInt(), equalTo(0x99))
    }

    @Test
    fun `batteryBackedRam returns the same buffer SaveRam will persist`() {
        val mapper = newMapper68()
        val ram = mapper.batteryBackedRam()
        assertThat(ram?.size, equalTo(0x2000))
        mapper.cpuWrite(0x6000, 0xAB.toByte())
        assertThat(ram!![0].toUnsignedInt(), equalTo(0xAB))
    }

    @Test
    fun `writing to PRG-RAM sets batteryDirty`() {
        val mapper = newMapper68()
        assertThat(mapper.batteryDirty, equalTo(false))
        mapper.cpuWrite(0x6000, 0xCD.toByte())
        assertThat(mapper.batteryDirty, equalTo(true))
    }


    @Test
    fun `writing to 6000-7FFF arms the licensing timer and unmaps 8000-BFFF`() {
        val mapper = newMapper68(prg16k = 4)
        mapper.cpuWrite(0x6000, 0x42.toByte())
        mapper.dataBus = 0x77.toByte()
        assertThat("open bus during licensing window",
            mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0x77))
        assertThat("page 1 stays mapped",
            mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(3))
    }

    @Test
    fun `licensing timer counts down via tickCpuCycle`() {
        val mapper = newMapper68(prg16k = 4)
        mapper.cpuWrite(0x6000, 0x01.toByte())
        assertThat(mapper.snapshot().registers["licensingTimer"]!! > 0, equalTo(true))
        repeat(100) { mapper.tickCpuCycle() }
        mapper.dataBus = 0x77.toByte()
        assertThat("still unmapped after 100 cycles",
            mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0x77))
    }

    @Test
    fun `licensing timer expires after 1024 times 105 cycles`() {
        val mapper = newMapper68(prg16k = 4)
        mapper.cpuWrite(0x6000, 0x01.toByte())
        repeat(1024 * 105 + 1) { mapper.tickCpuCycle() }
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `tickCpuCycle is a no-op when the licensing timer is already zero`() {
        val mapper = newMapper68(prg16k = 4)
        repeat(100) { mapper.tickCpuCycle() }
        assertThat(mapper.snapshot().registers["licensingTimer"]!!, equalTo(0))
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `writes to PRG-RAM also arm the licensing timer per Mesen2`() {
        val mapper = newMapper68(prg16k = 4)
        mapper.cpuWrite(0x7FFF, 0x00.toByte())
        mapper.dataBus = 0x55.toByte()
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0x55))
    }


    @Test
    fun `save and load round-trips banking and PRG-RAM contents`() {
        val original = newMapper68(prg16k = 8, chr2k = 16, batteryFlag = true)
        original.cpuWrite(0x8000, 0x05)
        original.cpuWrite(0x9000, 0x06)
        original.cpuWrite(0xA000, 0x07)
        original.cpuWrite(0xB000, 0x09)
        original.cpuWrite(0xE000, 0x01)
        original.cpuWrite(0xF000, 0x13)
        original.cpuWrite(0x6000, 0x42.toByte())

        val originalSnapshot = original.snapshot()

        val bytes = ByteArrayOutputStream()
            .also { original.saveState(DataOutputStream(it)) }
            .toByteArray()

        val restored = newMapper68(prg16k = 8, chr2k = 16, batteryFlag = true)
        restored.loadState(DataInputStream(ByteArrayInputStream(bytes)))

        repeat(1024 * 105 + 1) { restored.tickCpuCycle() }

        assertThat(restored.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        assertThat(restored.cpuRead(0xC000).toUnsignedInt(), equalTo(7))
        assertThat(restored.ppuRead(0x0000).toUnsignedInt(), equalTo(5))
        assertThat(restored.ppuRead(0x0800).toUnsignedInt(), equalTo(6))
        assertThat(restored.ppuRead(0x1000).toUnsignedInt(), equalTo(7))
        assertThat(restored.ppuRead(0x1800).toUnsignedInt(), equalTo(9))
        assertThat(restored.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
        assertThat(restored.cpuRead(0x6000).toUnsignedInt(), equalTo(0x42))
        assertThat(restored.snapshot().banks, equalTo(originalSnapshot.banks))
        val restoredRegs = restored.snapshot().registers
        val originalRegs = originalSnapshot.registers
        listOf("mirroringMode", "useChrForNametables", "usingExternalRom",
               "prgRamEnabled", "ntReg0", "ntReg1").forEach { key ->
            assertThat("register $key round-tripped",
                restoredRegs[key], equalTo(originalRegs[key]))
        }
    }
}