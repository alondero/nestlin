package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Mapper3Test {

    private fun buildIne(prg: ByteArray, chr: ByteArray, mapperId: Int = 3): ByteArray {
        require(prg.size % 0x4000 == 0) { "PRG must be a multiple of 16KB" }
        require(chr.size % 0x2000 == 0) { "CHR must be a multiple of 8KB" }
        val header = ByteArray(16).apply {
            this[0] = 'N'.code.toByte(); this[1] = 'E'.code.toByte()
            this[2] = 'S'.code.toByte(); this[3] = 0x1A.toByte()
            this[4] = (prg.size / 0x4000).toByte()
            this[5] = (chr.size / 0x2000).toByte()
            this[6] = ((mapperId and 0x0F) shl 4).toByte()
            this[7] = (mapperId and 0xF0).toByte()
        }
        return header + prg + chr
    }

    private fun makeStampedChr(banks8k: Int): ByteArray {
        val chr = ByteArray(banks8k * 0x2000)
        for (bank in 0 until banks8k) {
            chr[bank * 0x2000] = bank.toByte()
            chr[bank * 0x2000 + 0x1FFF] = (bank xor 0xFF).toByte()
        }
        return chr
    }

    private fun newMapper3(): Mapper3 {
        val chr = makeStampedChr(banks8k = 4)
        val prg = ByteArray(0x4000 * 2) { 0xFF.toByte() }
        val gp = GamePak(buildIne(prg, chr))
        return gp.createMapper() as Mapper3
    }

    @Test
    fun `defaults to bank 0`() {
        val m = newMapper3()
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        assertThat(m.ppuRead(0x1FFF).toUnsignedInt(), equalTo(0 xor 0xFF))
    }

    @Test
    fun `write to $8000 selects CHR bank`() {
        val m = newMapper3()
        m.cpuWrite(0x8000, 2.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(2))
        assertThat(m.ppuRead(0x1FFF).toUnsignedInt(), equalTo(2 xor 0xFF))
    }

    @Test
    fun `write to $C000 selects CHR bank (Star Soldier path)`() {
        val m = newMapper3()
        m.cpuWrite(0xC000, 1.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `write to $D030 selects CHR bank (exact Star Soldier address)`() {
        val m = newMapper3()
        m.cpuWrite(0xD030, 0x31.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `write to $FFFF selects CHR bank (upper window boundary)`() {
        val m = newMapper3()
        m.cpuWrite(0xFFFF, 3.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(3))
    }

    @Test
    fun `16KB PRG does not crash reading $C000-$FFFF (issue 231)`() {
        val prg = ByteArray(0x4000).also { it[0] = 0x5A.toByte() }
        val gp = GamePak(buildIne(prg, makeStampedChr(banks8k = 1)))
        val m = gp.createMapper() as Mapper3

        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0x5A))
        assertThat(m.cpuRead(0xC000).toUnsignedInt(), equalTo(0x5A))
    }

    @Test
    fun `16KB PRG mirrors $C000-$FFFF from $8000-$BFFF byte-for-byte (issue 231)`() {
        val prg = ByteArray(0x4000) { i -> (i and 0xFF).toByte() }
        val gp = GamePak(buildIne(prg, makeStampedChr(banks8k = 1)))
        val m = gp.createMapper() as Mapper3

        for (addr in 0x8000..0xFFFF) {
            val mirroredLowByte = (addr - 0x8000).toByte()
            assertThat(
                m.cpuRead(addr).toUnsignedInt(),
                equalTo(mirroredLowByte.toUnsignedInt()),
                message = { "16KB PRG mirror: addr=\$${addr.toString(16)}" },
            )
        }
    }

    @Test
    fun `32KB PRG still works (sanity check the fix)`() {
        val prg = ByteArray(0x8000) { i -> (i and 0xFF).toByte() }
        val gp = GamePak(buildIne(prg, makeStampedChr(banks8k = 1)))
        val m = gp.createMapper() as Mapper3

        for (addr in 0x8000..0xFFFF) {
            assertThat(
                m.cpuRead(addr).toUnsignedInt(),
                equalTo((addr - 0x8000).toByte().toUnsignedInt()),
            )
        }
    }
}
