package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import com.github.alondero.nestlin.testutil.testGamePak
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class Mapper34Test {


    private fun newBnrom(): Mapper34 {
        val pak = testGamePak {
            mapper = 34
            prgKb = 128
            chrKb = 8
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 4)
        }
        return pak.createMapper() as Mapper34
    }

    private fun newBnromVertical(): Mapper34 {
        val pak = testGamePak {
            mapper = 34
            prgKb = 64
            chrKb = 8
            verticalMirroring = true
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 4)
        }
        return pak.createMapper() as Mapper34
    }

    private fun newBnromChrRam(): Mapper34 {
        val pak = testGamePak {
            mapper = 34
            prgKb = 32
            chrKb = 0
            stampPrgBanks(windowKb = 32)
        }
        return pak.createMapper() as Mapper34
    }


    private fun newNina001(): Mapper34 {
        val pak = testGamePak {
            mapper = 34
            submapper = 1
            prgKb = 64
            chrKb = 16
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 4)
        }
        return pak.createMapper() as Mapper34
    }

    private fun newNina001Vertical(): Mapper34 {
        val pak = testGamePak {
            mapper = 34
            submapper = 1
            prgKb = 64
            chrKb = 16
            verticalMirroring = true
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 4)
        }
        return pak.createMapper() as Mapper34
    }

    private fun newNina001ChrRam(): Mapper34 {
        val pak = testGamePak {
            mapper = 34
            submapper = 1
            prgKb = 64
            chrKb = 0
            stampPrgBanks(windowKb = 32)
        }
        return pak.createMapper() as Mapper34
    }



    @Test
    fun `BNROM PRG bank select uses low 3 bits of write value`() {
        val m = newBnrom()
        m.cpuWrite(0x8000, 0x02.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(2))
    }

    @Test
    fun `BNROM PRG high bits (4-7) are ignored`() {
        val m = newBnrom()
        m.cpuWrite(0xC000, 0xF5.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.banks["prgBank"], equalTo(5))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `BNROM any write in 8000-FFFF fires the bank register`() {
        val m = newBnrom()
        m.cpuWrite(0x8000, 0x01.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
        m.cpuWrite(0xFFFF, 0x03.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
        m.cpuWrite(0xABCD, 0x02.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(2))
    }

    @Test
    fun `BNROM writes below 8000 do not fire the register`() {
        val m = newBnrom()
        m.cpuWrite(0x6000, 0x03.toSignedByte())
        m.cpuWrite(0x7FFF, 0x03.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `BNROM all 4 PRG banks are reachable`() {
        val m = newBnrom()
        for (bank in 0..3) {
            m.cpuWrite(0x8000, bank.toSignedByte())
            assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(bank))
        }
    }

    @Test
    fun `BNROM PRG bank numbers larger than bank count wrap modulo`() {
        val m = newBnrom()
        m.cpuWrite(0x8000, 0xFF.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(3))
    }


    @Test
    fun `BNROM CHR bank select uses bits 3-4`() {
        val pak = testGamePak {
            mapper = 34
            submapper = 2
            prgKb = 64
            chrKb = 16
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 8)
        }
        val m = pak.createMapper() as Mapper34

        m.cpuWrite(0x8000, 0x00.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        m.cpuWrite(0x8000, 0x08.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `BNROM CHR high bits (5-7) are ignored`() {
        val m = testGamePak {
            mapper = 34
            submapper = 2
            prgKb = 64
            chrKb = 16
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 8)
        }.createMapper() as Mapper34
        m.cpuWrite(0x8000, 0xFF.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
    }


    @Test
    fun `BNROM with 0 CHR falls back to 8KB CHR-RAM`() {
        val m = newBnromChrRam()
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        m.ppuWrite(0x1234, 0xAB.toSignedByte())
        assertThat(m.ppuRead(0x1234).toUnsignedInt(), equalTo(0xAB))
    }

    @Test
    fun `BNROM mirroring follows iNES header (horizontal)`() {
        assertThat(newBnrom().currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `BNROM mirroring follows iNES header (vertical)`() {
        assertThat(newBnromVertical().currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `BNROM batteryBackedRam is null`() {
        assertThat(newBnrom().batteryBackedRam(), equalTo(null))
    }

    @Test
    fun `BNROM saveState then loadState round-trips banks`() {
        val m = newBnrom()
        m.cpuWrite(0x8000, 0x15.toSignedByte())
        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = newBnrom()
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }
        assertThat(fresh.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
        assertThat(fresh.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        val snap = fresh.snapshot()
        assertThat(snap.banks["prgBank"], equalTo(5))
        assertThat(snap.banks["chrBank"], equalTo(2))
    }

    @Test
    fun `BNROM saveState rejects when variant mismatches`() {
        val m = newBnrom()
        m.cpuWrite(0x8000, 0x01.toSignedByte())
        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = newNina001()
        assertThrows<SaveState.IncompatibleSaveStateException> {
            DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }
        }
    }


    @Test
    fun `NINA-001 7FFD bit 0 selects the 32KB PRG bank`() {
        val m = newNina001()
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        m.cpuWrite(0x7FFD, 0x01.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `NINA-001 7FFD high bits are masked off`() {
        val m = newNina001()
        m.cpuWrite(0x7FFD, 0xFF.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.banks["prgBank"], equalTo(1))
    }

    @Test
    fun `NINA-001 writes outside 7FFD-7FFF do not select PRG`() {
        val m = newNina001()
        m.cpuWrite(0x8000, 0xFF.toSignedByte())
        m.cpuWrite(0x7FFE, 0xFF.toSignedByte())
        m.cpuWrite(0x7FFF, 0xFF.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `NINA-001 7FFE selects 4KB CHR bank 0 at PPU 0000-0FFF`() {
        val m = newNina001()
        m.cpuWrite(0x7FFE, 0x02.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(2))
    }

    @Test
    fun `NINA-001 7FFF selects 4KB CHR bank 1 at PPU 1000-1FFF`() {
        val m = newNina001()
        m.cpuWrite(0x7FFF, 0x03.toSignedByte())
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(3))
    }

    @Test
    fun `NINA-001 two 4KB CHR windows are independent`() {
        val m = newNina001()
        m.cpuWrite(0x7FFE, 0x01.toSignedByte())
        m.cpuWrite(0x7FFF, 0x02.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
        assertThat(m.ppuRead(0x1000).toUnsignedInt(), equalTo(2))
    }

    @Test
    fun `NINA-001 CHR high nibble is masked off`() {
        val m = newNina001()
        m.cpuWrite(0x7FFE, 0xFF.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.banks["chrBank0"], equalTo(15))
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(3))
    }


    @Test
    fun `NINA-001 6000-7FFF is 8KB PRG-RAM (excluding the three register addresses)`() {
        val m = newNina001()
        assertThat(m.cpuRead(0x6000).toUnsignedInt(), equalTo(0))
        m.cpuWrite(0x6000, 0xAB.toSignedByte())
        m.cpuWrite(0x7000, 0xCD.toSignedByte())
        assertThat(m.cpuRead(0x6000).toUnsignedInt(), equalTo(0xAB))
        assertThat(m.cpuRead(0x7000).toUnsignedInt(), equalTo(0xCD))
    }

    @Test
    fun `NINA-001 writes to PRG-RAM set batteryDirty`() {
        val m = newNina001()
        assertThat(m.batteryDirty, equalTo(false))
        m.cpuWrite(0x6000, 0x01.toSignedByte())
        assertThat(m.batteryDirty, equalTo(true))
    }

    @Test
    fun `NINA-001 batteryBackedRam returns the 8KB buffer`() {
        val m = newNina001()
        val ram = m.batteryBackedRam()
        Assertions.assertNotNull(ram)
        assertThat(ram!!.size, equalTo(0x2000))
    }

    @Test
    fun `NINA-001 PRG-RAM and PRG ROM do not alias`() {
        val m = newNina001()
        m.cpuWrite(0x6000, 0xAB.toSignedByte())
        m.cpuWrite(0x7FFD, 0x01.toSignedByte())
        assertThat(m.cpuRead(0x6000).toUnsignedInt(), equalTo(0xAB))
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
    }


    @Test
    fun `NINA-001 with 0 CHR falls back to 8KB CHR-RAM`() {
        val m = newNina001ChrRam()
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(0))
        m.ppuWrite(0x1234, 0xAB.toSignedByte())
        assertThat(m.ppuRead(0x1234).toUnsignedInt(), equalTo(0xAB))
        assertThat(m.ppuRead(0x1234).toUnsignedInt(), equalTo(0xAB))
    }

    @Test
    fun `NINA-001 mirroring follows iNES header (horizontal)`() {
        assertThat(newNina001().currentMirroring(), equalTo(Mapper.MirroringMode.HORIZONTAL))
    }

    @Test
    fun `NINA-001 mirroring follows iNES header (vertical)`() {
        assertThat(newNina001Vertical().currentMirroring(), equalTo(Mapper.MirroringMode.VERTICAL))
    }

    @Test
    fun `NINA-001 saveState then loadState round-trips all state`() {
        val m = newNina001()
        m.cpuWrite(0x7FFD, 0x01.toSignedByte())
        m.cpuWrite(0x7FFE, 0x02.toSignedByte())
        m.cpuWrite(0x7FFF, 0x03.toSignedByte())
        m.cpuWrite(0x6000, 0xAB.toSignedByte())
        m.cpuWrite(0x7000, 0xCD.toSignedByte())

        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = newNina001()
        DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }

        assertThat(fresh.cpuRead(0x8000).toUnsignedInt(), equalTo(1))
        assertThat(fresh.ppuRead(0x0000).toUnsignedInt(), equalTo(2))
        assertThat(fresh.ppuRead(0x1000).toUnsignedInt(), equalTo(3))
        assertThat(fresh.cpuRead(0x6000).toUnsignedInt(), equalTo(0xAB))
        assertThat(fresh.cpuRead(0x7000).toUnsignedInt(), equalTo(0xCD))
    }

    @Test
    fun `NINA-001 saveState rejects when variant mismatches`() {
        val m = newNina001()
        m.cpuWrite(0x7FFD, 0x01.toSignedByte())
        val bytes = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        val fresh = newBnrom()
        assertThrows<SaveState.IncompatibleSaveStateException> {
            DataInputStream(ByteArrayInputStream(bytes)).use { fresh.loadState(it) }
        }
    }

    @Test
    fun `corrupted variant ordinal raises IncompatibleSaveStateException with unknown ordinal in message`() {
        listOf(99, -1, Int.MAX_VALUE, Int.MIN_VALUE).forEach { badOrdinal ->
            val patched = saveStateBytesWithPatchedOrdinal(newBnrom(), badOrdinal)
            val fresh = newBnrom()
            assertThrowsWithMessage<SaveState.IncompatibleSaveStateException>(
                "unknown($badOrdinal)",
            ) {
                DataInputStream(ByteArrayInputStream(patched)).use { fresh.loadState(it) }
            }
        }
    }

    private fun saveStateBytesWithPatchedOrdinal(m: Mapper34, badOrdinal: Int): ByteArray {
        val original = ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { m.saveState(it) }
            baos.toByteArray()
        }
        return ByteArrayOutputStream().use { baos ->
            DataOutputStream(baos).use { dos ->
                dos.writeByte(original[0].toInt())
                dos.writeInt(badOrdinal)
                dos.write(original, 5, original.size - 5)
            }
            baos.toByteArray()
        }
    }


    @Test
    fun `NES 2_0 submapper 1 always selects NINA-001`() {
        val m = testGamePak {
            mapper = 34
            submapper = 1
            prgKb = 32
            chrKb = 0
        }.createMapper() as Mapper34
        m.cpuWrite(0x7FFD, 0x01.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `NES 2_0 submapper 2 always selects BNROM`() {
        val m = testGamePak {
            mapper = 34
            submapper = 2
            prgKb = 32
            chrKb = 16
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 8)
        }.createMapper() as Mapper34
        m.cpuWrite(0x8000, 0x08.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
        assertThat(m.batteryBackedRam(), equalTo(null))
    }

    @Test
    fun `plain iNES heuristic picks NINA-001 when CHR greater than 8KB`() {
        val m = testGamePak {
            mapper = 34
            prgKb = 32
            chrKb = 16
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 4)
        }.createMapper() as Mapper34
        m.cpuWrite(0x7FFE, 0x01.toSignedByte())
        assertThat(m.ppuRead(0x0000).toUnsignedInt(), equalTo(1))
    }

    @Test
    fun `plain iNES heuristic picks BNROM when CHR is 8KB`() {
        val m = testGamePak {
            mapper = 34
            prgKb = 32
            chrKb = 8
            stampPrgBanks(windowKb = 32)
            stampChrBanks(windowKb = 8)
        }.createMapper() as Mapper34
        m.cpuWrite(0x8000, 0x05.toSignedByte())
        assertThat(m.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
        assertThat(m.batteryBackedRam(), equalTo(null))
    }

    @Test
    fun `plain iNES 0 CHR defaults to BNROM decode`() {
        val m = testGamePak {
            mapper = 34
            prgKb = 32
            chrKb = 0
            stampPrgBanks(windowKb = 32)
        }.createMapper() as Mapper34
        assertThat(m.batteryBackedRam(), equalTo(null))
    }


    @Test
    fun `BNROM snapshot reports BNROM variant and BNROM-style bank keys`() {
        val m = newBnrom()
        m.cpuWrite(0x8000, 0x15.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.mapperId, equalTo(34))
        assertThat(snap.type, equalTo("BNROM"))
        assertThat(snap.banks["variant"], equalTo(0))
        assertThat(snap.banks["prgBank"], equalTo(5))
        assertThat(snap.banks["chrBank"], equalTo(2))
        assertThat(snap.prgRam, equalTo(null))
    }

    @Test
    fun `NINA-001 snapshot reports NINA-001 variant and three bank keys`() {
        val m = newNina001()
        m.cpuWrite(0x7FFD, 0x01.toSignedByte())
        m.cpuWrite(0x7FFE, 0x02.toSignedByte())
        m.cpuWrite(0x7FFF, 0x03.toSignedByte())
        m.cpuWrite(0x6000, 0xAB.toSignedByte())
        val snap = m.snapshot()
        assertThat(snap.mapperId, equalTo(34))
        assertThat(snap.type, equalTo("NINA-001"))
        assertThat(snap.banks["variant"], equalTo(1))
        assertThat(snap.banks["prgBank"], equalTo(1))
        assertThat(snap.banks["chrBank0"], equalTo(2))
        assertThat(snap.banks["chrBank1"], equalTo(3))
        Assertions.assertNotNull(snap.prgRam)
        assertThat(snap.prgRam!![0].toUnsignedInt(), equalTo(0xAB))
    }
}