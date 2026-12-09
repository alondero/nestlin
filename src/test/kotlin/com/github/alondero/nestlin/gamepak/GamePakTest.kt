package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.BadHeaderException
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.containsSubstring
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

private inline fun assertBadHeader(block: () -> Unit): BadHeaderException {
    try {
        block()
    } catch (e: BadHeaderException) {
        return e
    } catch (e: Throwable) {
        throw AssertionError("Expected BadHeaderException, got ${e.javaClass.simpleName}: ${e.message}", e)
    }
    throw AssertionError("Expected BadHeaderException, but no exception was thrown")
}

class GamePakTest {

    @Test
    fun MapperAsHighNybblesOf6ByteAsLowAnd7ByteAsHigh() {
        val header = Header(ByteArray(16, {when (it) {
            6 -> 0b00010000
            7 -> 0b01000000
            else -> 0
        }}))

        assertThat(header.mapper, equalTo(0b01000001))
    }

    @Test
    fun nes20Byte7Bit4IsMapperBitNotTitleFlag() {
        val header = ByteArray(16)
        header[0] = 0x4E; header[1] = 0x45; header[2] = 0x53; header[3] = 0x1A
        header[6] = 0x02
        header[7] = 0x18.toByte()
        header[8] = 0x50.toByte()
        val h = Header(header)
        assertThat(h.isNes20, equalTo(true))
        assertThat(h.mapper, equalTo(16))
        assertThat(h.submapper, equalTo(5))
    }

    @Test
    fun plainInesByte7Bit4IsMapperBit() {
        val header = ByteArray(16)
        header[0] = 0x4E; header[1] = 0x45; header[2] = 0x53; header[3] = 0x1A
        header[6] = 0x00
        header[7] = 0x10.toByte()
        val h = Header(header)
        assertThat(h.isNes20, equalTo(false))
        assertThat(h.mapper, equalTo(16))
    }

    @Test
    fun nes20MapperFromByte8WorksForExtendedMappers() {
        val header = ByteArray(16)
        header[0] = 0x4E; header[1] = 0x45; header[2] = 0x53; header[3] = 0x1A
        header[7] = 0x08.toByte()
        header[8] = 0x01
        assertThat(Header(header).mapper, equalTo(256))
    }

    @Test
    fun nes20SubmapperNibbleDoesNotLeakIntoMapper() {
        val header = ByteArray(16)
        header[0] = 0x4E; header[1] = 0x45; header[2] = 0x53; header[3] = 0x1A
        header[7] = 0x08.toByte()
        header[8] = 0x51.toByte()
        val h = Header(header)
        assertThat(h.mapper, equalTo(256))
        assertThat(h.submapper, equalTo(5))
    }

    @Test
    fun plainInesMapperDecodeIsUnchanged() {
        val header = ByteArray(16)
        header[0] = 0x4E; header[1] = 0x45; header[2] = 0x53; header[3] = 0x1A
        header[6] = 0x21.toByte()
        header[7] = 0x10.toByte()
        val h = Header(header)
        assertThat(h.isNes20, equalTo(false))
        assertThat(h.mapper, equalTo(0x12))
    }


    @Test
    fun fourScreenBitIsSurfacedFromByte6Bit3() {
        val header = ByteArray(16)
        header[0] = 0x4E; header[1] = 0x45; header[2] = 0x53; header[3] = 0x1A
        header[6] = 0x08.toByte()
        val h = Header(header)
        assertThat(h.fourScreen, equalTo(true))
    }

    @Test
    fun fourScreenIsFalseWhenBit3Clear() {
        val header = ByteArray(16)
        header[0] = 0x4E; header[1] = 0x45; header[2] = 0x53; header[3] = 0x1A
        header[6] = 0x01.toByte()
        val h = Header(header)
        assertThat(h.fourScreen, equalTo(false))
        assertThat(h.mirroring, equalTo(Header.Mirroring.VERTICAL))
    }

    @Test
    fun fourScreenAndMirroringBitsAreIndependent() {
        val header = ByteArray(16)
        header[0] = 0x4E; header[1] = 0x45; header[2] = 0x53; header[3] = 0x1A
        header[6] = 0x09.toByte()
        val h = Header(header)
        assertThat(h.fourScreen, equalTo(true))
        assertThat(h.mirroring, equalTo(Header.Mirroring.VERTICAL))
    }


    @Test
    fun gamePakWithWrongMagicBytesThrowsBadHeaderException() {
        val data = ByteArray(24592) { i ->
            when (i) { 0 -> 'F'.code.toByte(); 1 -> 'O'.code.toByte(); 2 -> 'O'.code.toByte(); else -> 0 }
        }
        val ex = assertBadHeader { GamePak(data) }
        assertThat(ex.message ?: "", containsSubstring("NES"))
    }

    @Test
    fun gamePakWithMissing0x1AByteInHeaderThrowsBadHeaderException() {
        val data = ByteArray(24592)
        data[0] = 0x4E; data[1] = 0x45; data[2] = 0x53
        val ex = assertBadHeader { GamePak(data) }
        assertThat(ex.message ?: "", containsSubstring("NES"))
    }

    @Test
    fun gamePakShorterThanHeaderThrowsBadHeaderException() {
        val data = ByteArray(5)
        val ex = assertBadHeader { GamePak(data) }
        assertThat(ex.message ?: "", containsSubstring("16"))
    }

    @Test
    fun gamePakWithDeclaredPrgLargerThanFileThrowsBadHeaderException() {
        val data = ByteArray(32)
        data[0] = 0x4E; data[1] = 0x45; data[2] = 0x53; data[3] = 0x1A.toByte()
        data[4] = 32
        data[5] = 0
        val ex = assertBadHeader { GamePak(data) }
        assertThat(ex.message ?: "", containsSubstring("32"))
    }

    @Test
    fun gamePakWithDeclaredChrLargerThanFileThrowsBadHeaderException() {
        val data = ByteArray(16 + 16384)
        data[0] = 0x4E; data[1] = 0x45; data[2] = 0x53; data[3] = 0x1A.toByte()
        data[4] = 1
        data[5] = 16
        val ex = assertBadHeader { GamePak(data) }
        assertThat(ex.message ?: "", containsSubstring("16"))
    }

    @Test
    fun gamePakWithZeroPrgBanksThrowsBadHeaderException() {
        val data = ByteArray(16)
        data[0] = 0x4E; data[1] = 0x45; data[2] = 0x53; data[3] = 0x1A.toByte()
        data[4] = 0
        data[5] = 0
        val ex = assertBadHeader { GamePak(data) }
        assertThat(ex.message ?: "", containsSubstring("byte 4"))
        assertThat(ex.message ?: "", containsSubstring("PRG"))
    }

    @Test
    fun gamePakWithMaxUnsignedPrgBankCountDoesNotThrowIllegalArgument() {
        val data = ByteArray(16 + 16384 * 255)
        data[0] = 0x4E; data[1] = 0x45; data[2] = 0x53; data[3] = 0x1A.toByte()
        data[4] = 0xFF.toByte()
        data[5] = 0
        val gp = GamePak(data)
        assertThat(gp.programRom.size, equalTo(16384 * 255))
    }

    @Test
    fun nameFallsBackToDisplayNameAndNeverReadsPrgAsTitle() {
        val data = ByteArray(16 + 16384 + 8192)
        data[0] = 0x4E; data[1] = 0x45; data[2] = 0x53; data[3] = 0x1A
        data[4] = 0x01
        data[5] = 0x01
        data[7] = 0x10.toByte()
        data[0x10] = 0x80.toByte(); data[0x11] = 0x99.toByte()

        val gamePak = GamePak(data, "Crayon Shin-chan - Ora to Poi Poi (Japan)")
        assertThat(gamePak.name, equalTo("Crayon Shin-chan - Ora to Poi Poi (Japan)"))
    }
}
