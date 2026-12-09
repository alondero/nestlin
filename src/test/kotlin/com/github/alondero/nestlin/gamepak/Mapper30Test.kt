package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.testutil.testGamePak
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class Mapper30Test {

    private fun newMapper(
        prgKb: Int = 512,
        chrKb: Int = 0,
        submapper: Int? = null,
        fourScreen: Boolean = false,
        verticalMirroring: Boolean = false,
        battery: Boolean = false
    ): Mapper30 {
        val pak = testGamePak {
            mapper = 30
            this.prgKb = prgKb
            this.chrKb = chrKb
            stampPrgBanks(windowKb = 16)
            if (chrKb > 0) stampChrBanks(windowKb = 8)
            this.fourScreen = fourScreen
            this.verticalMirroring = verticalMirroring
            this.battery = battery
            submapper?.let { this.submapper = it }
        }
        return pak.createMapper() as Mapper30
    }


    @Test
    fun `mapper 30 is selected for header mapper 30`() {
        @Suppress("USELESS_IS_CHECK")
        assertThat(newMapper() is Mapper30, equalTo(true))
    }


    @Test
    fun `PRG bank 0 reads at 8000 by default`() {
        val m = newMapper(prgKb = 128)
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `PRG bank select uses bits 0-4 (5 bits)`() {
        val m = newMapper(prgKb = 512)
        for (bank in 0..31) {
            m.cpuWrite(0x8000, bank.toSignedByte())
            assertThat("bank $bank at \$8000", m.cpuRead(0x8000).toUnsignedInt(), equalTo(bank))
        }
    }

    @Test
    fun `C000 window is hard-wired to the last PRG bank`() {
        val m = newMapper(prgKb = 256)
        m.cpuWrite(0x8000, 0x07.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(7))
        assertThat("\$C000-\$FFFF stays at last bank 15", m.cpuRead(0xC000).toUnsignedInt(), equalTo(15))
    }

    @Test
    fun `oversized bank number wraps modulo bank count`() {
        val m = newMapper(prgKb = 64)
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
        m.cpuWrite(0xFFFF, 0x1F.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
    }

    @Test
    fun `writes below 8000 are ignored`() {
        val m = newMapper(prgKb = 64)
        m.cpuWrite(0x8000, 0x02.toSignedByte())
        m.cpuWrite(0x7FFF, 0x03.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(2))
    }

    @Test
    fun `any address in 8000-FFFF drives the register`() {
        val m = newMapper(prgKb = 128)
        m.cpuWrite(0xC001, 0x05.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        m.cpuWrite(0xABCD, 0x06.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(6))
    }


    @Test
    fun `CHR-RAM bank 0 is the default window`() {
        val m = newMapper(chrKb = 0)
        m.ppuWrite(0x0000, 0xAA.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0xAA))
    }

    @Test
    fun `CHR-RAM bank select uses bits 5-6 (2 bits, 4 banks)`() {
        val m = newMapper(chrKb = 0)
        for (bank in 0..3) {
            m.cpuWrite(0x8000, ((bank shl 5) and 0xFF).toSignedByte())
            m.ppuWrite(0x0000, (0x10 + bank).toSignedByte())
            assertThat("bank $bank readback", m.ppuRead(0x0000).toUnsignedInt(),
                equalTo(0x10 + bank))
        }
    }

    @Test
    fun `CHR-RAM banks are isolated`() {
        val m = newMapper(chrKb = 0)
        m.cpuWrite(0x8000, 0x00.toSignedByte())
        m.ppuWrite(0x0000, 0xAA.toSignedByte())
        m.cpuWrite(0x8000, 0x20.toSignedByte())
        m.ppuWrite(0x0000, 0xBB.toSignedByte())
        m.cpuWrite(0x8000, 0x00.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0xAA))
        m.cpuWrite(0x8000, 0x20.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0xBB))
    }


    @Test
    fun `byte 6 bits 3,0 equal 00 selects fixed horizontal`() {
        val m = newMapper(fourScreen = false, verticalMirroring = false)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `byte 6 bits 3,0 equal 01 selects fixed vertical`() {
        val m = newMapper(fourScreen = false, verticalMirroring = true)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `byte 6 bits 3,0 equal 10 selects 1-screen switchable defaulting to lower`() {
        val m = newMapper(fourScreen = true, verticalMirroring = false)
        assertThat("default before any write", m.currentMirroring(),
            equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
    }

    @Test
    fun `byte 6 bits 3,0 equal 10 bit 7 toggles 1-screen lower or upper`() {
        val m = newMapper(fourScreen = true, verticalMirroring = false)
        m.cpuWrite(0x8000, 0x80.toSignedByte())
        assertThat("bit 7 = 1 → upper", m.currentMirroring(),
            equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
        m.cpuWrite(0x8000, 0x00.toSignedByte())
        assertThat("bit 7 = 0 → lower", m.currentMirroring(),
            equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
    }

    @Test
    fun `byte 6 bits 3,0 equal 11 enters four-screen mode`() {
        val m = newMapper(fourScreen = true, verticalMirroring = true)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_LOWER))
    }

    @Test
    fun `four-screen mode routes nametable reads to last 8 KiB of CHR-RAM`() {
        val m = newMapper(chrKb = 0, fourScreen = true, verticalMirroring = true)
        m.writeNametableOverride(0x2000, 0x77.toSignedByte())
        val read = m.readNametableOverride(0x2000)
        assertThat("readNametableOverride(\$2000) is non-null in 4-screen mode",
            read != null, equalTo(true))
        assertThat(read!!.toUnsignedInt(), equalTo(0x77))
    }

    @Test
    fun `four-screen mode routes nametable writes to last 8 KiB of CHR-RAM`() {
        val m = newMapper(chrKb = 0, fourScreen = true, verticalMirroring = true)
        val consumed = m.writeNametableOverride(0x2050, 0xCD.toSignedByte())
        assertThat("writeNametableOverride returns true (consumed) in 4-screen",
            consumed, equalTo(true))
        assertThat("byte round-trips through nametable override",
            m.readNametableOverride(0x2050)?.toUnsignedInt(), equalTo(0xCD))
    }

    @Test
    fun `four-screen nametable override covers full 2000-2FFF window`() {
        val m = newMapper(chrKb = 0, fourScreen = true, verticalMirroring = true)
        m.writeNametableOverride(0x2000, 0x11.toSignedByte())
        m.writeNametableOverride(0x27FF, 0x22.toSignedByte())
        m.writeNametableOverride(0x2800, 0x33.toSignedByte())
        m.writeNametableOverride(0x2FFF, 0x44.toSignedByte())
        assertThat(m.readNametableOverride(0x2000)?.toUnsignedInt(), equalTo(0x11))
        assertThat(m.readNametableOverride(0x27FF)?.toUnsignedInt(), equalTo(0x22))
        assertThat(m.readNametableOverride(0x2800)?.toUnsignedInt(), equalTo(0x33))
        assertThat(m.readNametableOverride(0x2FFF)?.toUnsignedInt(), equalTo(0x44))
    }

    @Test
    fun `non-four-screen mode does NOT claim nametable reads or writes`() {
        val m = newMapper(fourScreen = false, verticalMirroring = false)
        assertThat("read falls through", m.readNametableOverride(0x2000), equalTo(null))
        assertThat("write falls through", m.writeNametableOverride(0x2000, 0x00.toSignedByte()),
            equalTo(false))
    }

    @Test
    fun `1-screen switchable bit 7 toggles are independent of PRG bank`() {
        val m = newMapper(prgKb = 64, fourScreen = true, verticalMirroring = false)
        m.cpuWrite(0x8000, 0x81.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.ONE_SCREEN_UPPER))
    }


    @Test
    fun `submapper 3 default mirroring is vertical`() {
        val m = newMapper(submapper = 3)
        assertThat(m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `submapper 3 bit 7 toggles H over V`() {
        val m = newMapper(submapper = 3)
        m.cpuWrite(0x8000, 0x80.toSignedByte())
        assertThat("bit 7 = 1 → vertical", m.currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
        m.cpuWrite(0x8000, 0x00.toSignedByte())
        assertThat("bit 7 = 0 → horizontal", m.currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `submapper 4 ignores LED register writes at 8000-BFFF`() {
        val m = newMapper(prgKb = 128, submapper = 4)
        m.cpuWrite(0xC000, 0x07.toSignedByte())
        assertThat("PRG bank 7 set via \$C000", m.cpuRead(0x8000).toUnsignedInt(),
            equalTo(7))
        m.cpuWrite(0x9000, 0xFF.toSignedByte())
        assertThat("PRG bank unchanged by \$9000 write", m.cpuRead(0x8000).toUnsignedInt(),
            equalTo(7))
    }

    @Test
    fun `submapper 4 writes at C000-FFFF still drive the register`() {
        val m = newMapper(prgKb = 128, submapper = 4)
        m.cpuWrite(0xC000, 0x05.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
    }


    @Test
    fun `save state round-trips all soft state`() {
        val original = newMapper(chrKb = 0, fourScreen = true, verticalMirroring = false)
        original.cpuWrite(0xABCD, 0xA5.toSignedByte())
        original.ppuWrite(0x1000, 0x77.toSignedByte())
        original.ppuWrite(0x6000, 0x88.toSignedByte())

        val buffer = java.io.ByteArrayOutputStream().also {
            val out = java.io.DataOutputStream(it)
            original.saveState(out)
        }
        val restored = newMapper(chrKb = 0, fourScreen = true, verticalMirroring = false)
        restored.loadState(java.io.DataInputStream(java.io.ByteArrayInputStream(buffer.toByteArray())))

        assertThat("PRG bank restored", restored.cpuRead(0x8000).toUnsignedInt(), equalTo(5))
        assertThat("CHR-RAM bank 2 byte restored", restored.ppuRead(0x1000).toUnsignedInt(), equalTo(0x77))
    }

    @Test
    fun `save state version mismatch throws IncompatibleSaveStateException`() {
        val m = newMapper()
        val bad = java.io.ByteArrayOutputStream().also {
            val out = java.io.DataOutputStream(it)
            out.writeByte(0xFF)
        }
        val ex = assertThrows<SaveState.IncompatibleSaveStateException> {
            m.loadState(java.io.DataInputStream(java.io.ByteArrayInputStream(bad.toByteArray())))
        }
        assertThat(ex.message!!.contains("Mapper30"), equalTo(true))
    }


    @Test
    fun `snapshot exposes mapper id and bank fields`() {
        val m = newMapper(prgKb = 128, fourScreen = true, verticalMirroring = false)
        m.cpuWrite(0x8000, 0xE1.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.mapperId, equalTo(30))
        assertThat(snap.type, equalTo("UNROM512"))
        assertThat(snap.banks["prgBank"], equalTo(1))
        assertThat(snap.banks["chrBank"], equalTo(3))
        assertThat(snap.banks["mirroringBit"], equalTo(1))
        assertThat("CHR-RAM is 32 KiB", snap.chrRam!!.size, equalTo(0x8000))
    }
}