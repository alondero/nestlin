package com.github.alondero.nestlin

import com.github.alondero.nestlin.testutil.TestRoms
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class SaveStateTest {

    private fun newNestlinAtReset(): Nestlin {
        val nes = Nestlin()
        nes.loadBytes(TestRoms.nestestBytes())
        nes.powerReset()
        return nes
    }

    private fun runCpuSteps(nes: Nestlin, cpuTicks: Int) {
        repeat(cpuTicks) {
            repeat(3) { nes.ppu.tick() }
            nes.apu.tick()
            nes.cpu.tick()
        }
    }

    private fun snapshot(nes: Nestlin): ByteArray {
        val out = ByteArrayOutputStream()
        nes.saveState(out)
        return out.toByteArray()
    }

    private fun restore(nes: Nestlin, bytes: ByteArray) {
        nes.loadState(ByteArrayInputStream(bytes))
    }

    @Test
    fun `save then load then save is byte-identical (idempotence)`() {
        val nes = newNestlinAtReset()
        runCpuSteps(nes, 500)

        val saveA = snapshot(nes)
        restore(nes, saveA)
        val saveB = snapshot(nes)

        assertArrayEquals(saveA, saveB
        , "Save/load round-trip must preserve state byte-for-byte")
    }

    @Test
    fun `running K ticks from a restored state matches running K ticks from the original`() {
        val nes = newNestlinAtReset()
        runCpuSteps(nes, 500)

        val checkpoint = snapshot(nes)

        runCpuSteps(nes, 200)
        val expected = snapshot(nes)

        restore(nes, checkpoint)
        runCpuSteps(nes, 200)
        val actual = snapshot(nes)

        assertArrayEquals(expected, actual
        , "Restoring then running should produce the same state as running continuously")
    }

    @Test
    fun `state can be transplanted into a fresh Nestlin instance`() {
        val source = newNestlinAtReset()
        runCpuSteps(source, 500)
        val sourceBytes = snapshot(source)

        val target = newNestlinAtReset()
        restore(target, sourceBytes)
        val targetBytes = snapshot(target)

        assertArrayEquals(sourceBytes, targetBytes
        , "A save loaded into a freshly-reset Nestlin must yield the same state")
    }

    @Test
    fun `loading state without a loaded game throws`() {
        val nes = Nestlin()
        try {
            nes.loadState(ByteArrayInputStream(ByteArray(0)))
            fail("Expected IllegalStateException when loading state with no ROM")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("No game") == true)
        }
    }

    @Test
    fun `loading with bad magic header is rejected`() {
        val nes = newNestlinAtReset()
        val bogus = ByteArray(64) { 0xAA.toByte() }
        try {
            nes.loadState(ByteArrayInputStream(bogus))
            fail("Expected IncompatibleSaveStateException for bad magic")
        } catch (e: SaveState.IncompatibleSaveStateException) {
            assertTrue(e.message?.contains("magic") == true
            , "Expected magic mismatch message, got: ${e.message}")
        }
    }

    @Test
    fun `version field is at the documented format offset`() {
        val nes = newNestlinAtReset()
        val bytes = snapshot(nes)

        val magic = ((bytes[0].toInt() and 0xFF) shl 24) or
                ((bytes[1].toInt() and 0xFF) shl 16) or
                ((bytes[2].toInt() and 0xFF) shl 8) or
                (bytes[3].toInt() and 0xFF)
        val version = ((bytes[4].toInt() and 0xFF) shl 24) or
                ((bytes[5].toInt() and 0xFF) shl 16) or
                ((bytes[6].toInt() and 0xFF) shl 8) or
                (bytes[7].toInt() and 0xFF)

        assertThat(magic, equalTo(0x4E53544C))
        assertThat(version, equalTo(SaveState.VERSION))
    }

    @Test
    fun `mapper block with unknown version is rejected with a clear message`() {
        val nes = newNestlinAtReset()
        runCpuSteps(nes, 500)
        val bytes = snapshot(nes).copyOf()

        val versionByteOffset = bytes.size - 5
        assertThat(
            "Sanity check: the byte before the RA trailer length prefix should be the per-mapper version (1)",
            bytes[versionByteOffset].toInt() and 0xFF,
            equalTo(1)
        )
        bytes[versionByteOffset] = 99.toByte()

        try {
            restore(nes, bytes)
            fail("Expected IncompatibleSaveStateException for mapper version 99")
        } catch (e: SaveState.IncompatibleSaveStateException) {
            assertTrue(e.message?.contains("99") == true
            , "Expected the message to mention the rejected version, got: ${e.message}")
            assertTrue(e.message?.contains("Mapper0") == true
            , "Expected the message to identify the mapper, got: ${e.message}")
        }
    }
}
