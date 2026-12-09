package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import com.github.alondero.nestlin.testutil.testGamePak
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class Mapper4PrgBankingTest {

    @Test
    fun `one 8KB PRG bank clamps the second-to-last fixed bank to zero in both modes`() {
        val mapper = mapperWithPrgBankCount(1)

        assertThat(mapper.cpuRead(0xC000).toUnsignedInt(), equalTo(0))

        mapper.cpuWrite(0x8000, 0x40)
        assertThat(mapper.cpuRead(0x8000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `zero derived PRG banks clamps the last fixed bank to zero`() {
        val mapper = mapperWithPrgBankCount(0)

        assertThat(mapper.cpuRead(0xE000).toUnsignedInt(), equalTo(0))
    }

    @Test
    fun `mirroringOverride with out-of-range positive ordinal raises IncompatibleSaveStateException`() {
        listOf(99, Int.MAX_VALUE).forEach { badOrdinal ->
            val mapper = Mapper4(testGamePak { mapper = 4; prgKb = 16; chrKb = 8 })
            val bytes = ByteArrayOutputStream().use { baos ->
                DataOutputStream(baos).use { mapper.saveState(it) }
                baos.toByteArray()
            }
            val patched = ByteArrayOutputStream().use { baos ->
                DataOutputStream(baos).use { dos ->
                    dos.write(bytes, 0, bytes.size - 4)
                    dos.writeInt(badOrdinal)
                }
                baos.toByteArray()
            }
            assertThrowsWithMessage<SaveState.IncompatibleSaveStateException>(
                "Invalid mirroring override ordinal $badOrdinal",
            ) {
                DataInputStream(ByteArrayInputStream(patched)).use { mapper.loadState(it) }
            }
        }
    }

    private fun mapperWithPrgBankCount(prgBankCount: Int): Mapper4 {
        val gamePak = testGamePak {
            mapper = 4
            prgKb = 16
            chrKb = 8
            stampPrgBanks(windowKb = 8)
        }
        return Mapper4(gamePak).also { mapper ->
            Mapper4::class.java.getDeclaredField("prgBankCount").apply {
                isAccessible = true
                setInt(mapper, prgBankCount)
            }
        }
    }
}
