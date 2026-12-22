package com.github.alondero.nestlin

import com.github.alondero.nestlin.testutil.SyntheticRom
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class BatchedCoreDifferentialTest {

    @TestFactory
    fun `random programs leave both cores in identical states`(): List<DynamicTest> =
        SyntheticRom.BATCHED_MAPPERS.flatMap { mapper ->
            listOf(Region.NTSC, Region.PAL).map { region ->
                DynamicTest.dynamicTest("mapper $mapper $region") {
                    repeat(SEEDS) { seed -> compare(mapper, region, seed) }
                }
            }
        }

    @Test
    fun `advance finishes the instruction in progress or stops at the end of a frame`() {
        val nes = boot(SyntheticRom.image(0, 3, program = { prg, random -> writeProgram(prg, random, 0) }), Region.NTSC)
        var elapsed = 0L
        repeat(2_000) { index ->
            val before = nes.ppu.completedFrames
            val requested = 1 + index % 97
            val advanced = nes.advance(requested)
            elapsed += advanced
            assertTrue(advanced in requested until requested + LONGEST_INSTRUCTION || nes.ppu.completedFrames == before + 1)
        }
        assertEquals(elapsed * 3, nes.ppu.ticksElapsed)
    }

    @Test
    fun `an unread completed frame does not shorten later calls`() {
        val nes = boot(SyntheticRom.image(0, 3, program = { prg, random -> writeProgram(prg, random, 0) }), Region.NTSC)
        while (nes.ppu.completedFrames == 0L) nes.advance(1_789)
        assertTrue(nes.advance(1_789) >= 1_789)
    }

    @Test
    fun `rewind captures identical snapshots`() {
        val rom = SyntheticRom.image(4, 9, program = { prg, random -> writeProgram(prg, random, 4) })
        val batched = boot(rom, Region.NTSC).apply { config.rewindEnabled = true }
        val reference = boot(rom, Region.NTSC).apply { config.rewindEnabled = true }
        repeat(12) {
            batched.runFrame()
            do { reference.stepCpuCycle() } while (!reference.ppu.frameJustCompleted())
        }
        repeat(10) {
            val expected = requireNotNull(reference.rewindBuffer.rewindSnapshot())
            val actual = requireNotNull(batched.rewindBuffer.rewindSnapshot())
            assertArrayEquals(expected.bytes.copyOf(expected.length), actual.bytes.copyOf(actual.length))
        }
    }

    @Test
    fun `turning batching off keeps the reference core in use`() {
        val nes = boot(SyntheticRom.image(0, 3, program = { prg, random -> writeProgram(prg, random, 0) }), Region.NTSC)
        nes.config.batchedExecution = false
        assertEquals(1, nes.advance(1))
        assertEquals(1_001, nes.advance(1_001))
    }

    @Test
    fun `zapper polled mid frame sees the beam where the reference core has it`() {
        val body = intArrayOf(
            0xA9, 0x00, 0x8D, 0x00, 0x20, 0x8D, 0x01, 0x20,
            0xA9, 0x3F, 0x8D, 0x06, 0x20, 0xA9, 0x00, 0x8D, 0x06, 0x20, 0xA9, 0x30, 0x8D, 0x07, 0x20,
            0xA9, 0x00, 0x8D, 0x06, 0x20, 0x8D, 0x06, 0x20,
            0xAD, 0x17, 0x40, 0x9D, 0x00, 0x02, 0x29, 0x08, 0xD0, 0x03, 0xEE, 0x00, 0x03, 0xE8, 0x4C, 0x5F, 0x80,
        )
        for (region in listOf(Region.NTSC, Region.PAL)) {
            for (padding in 0 until 8) {
                val rom = SyntheticRom.image(0, padding) { prg, random ->
                    writeProgram(prg, random, 0)
                    for (bank in prg.indices step BANK) {
                        body.forEachIndexed { index, byte -> prg[bank + 0x40 + index] = byte.toByte() }
                    }
                }
                compare(rom, region, Random(padding), "zapper $padding $region", ::attachZapper)
            }
        }
    }

    @Test
    fun `scanline interrupt raised while polling status is taken on time`() {
        val poll = intArrayOf(0x2C, 0x02, 0x20, 0x10, 0xFB, 0x4C, 0x40, 0x80)
        for (padding in 0 until 24) {
            val rom = SyntheticRom.image(4, padding) { prg, random ->
                writeProgram(prg, random, 4)
                for (bank in prg.indices step BANK) {
                    val setup = intArrayOf(
                        0xA9, 0x18, 0x8D, 0x00, 0x20, 0xA9, 0x00, 0x8D, 0x00, 0xC0, 0x8D, 0x01, 0xC0, 0x8D, 0x01, 0xE0, 0x58,
                        0xA9, 0x20, 0x8D, 0x06, 0x20, 0x8D, 0x06, 0x20, 0xAD, 0x07, 0x20,
                    ) + IntArray(padding) { 0xEA }
                    (setup + poll).forEachIndexed { index, byte -> prg[bank + 0x40 + index] = byte.toByte() }
                }
            }
            for (region in listOf(Region.NTSC, Region.PAL)) compare(rom, region, Random(padding), "poll $padding $region")
        }
    }

    @Test
    fun `unmapped cartridge reads see the same open bus`() {
        for (mapper in SyntheticRom.BATCHED_MAPPERS) {
            val rom = SyntheticRom.image(mapper, mapper) { prg, random ->
                writeProgram(prg, random, mapper)
                val body = intArrayOf(
                    0xA2, 0x04, 0xAD, 0x34, 0x52, 0x8D, 0x00, 0x03, 0xBD, 0x10, 0x43, 0x8D, 0x01, 0x03,
                    0xBD, 0xFF, 0x71, 0x8D, 0x02, 0x03, 0xA9, 0x47, 0x85, 0x11, 0xA0, 0x03, 0xB1, 0x10, 0x8D, 0x03, 0x03,
                    0x2C, 0x00, 0x66, 0x08, 0x68, 0x8D, 0x04, 0x03, 0x4C, 0x40, 0x80,
                )
                for (bank in prg.indices step BANK) body.forEachIndexed { index, byte -> prg[bank + 0x40 + index] = byte.toByte() }
            }
            compare(rom, Region.NTSC, Random(mapper), "mapper $mapper open bus")
        }
    }

    private fun compare(mapper: Int, region: Region, seed: Int) {
        val rom = SyntheticRom.image(mapper, seed * 1_000 + mapper, program = { prg, random -> writeProgram(prg, random, mapper) })
        val devices: (Nestlin) -> Unit = if (seed and 1 == 0) { _ -> } else ::attachZapper
        compare(rom, region, Random(seed), "mapper $mapper $region seed $seed", devices)
    }

    private fun attachZapper(nes: Nestlin) {
        nes.memory.useZapper(1)
        nes.memory.setZapperProviders(trigger = { false }, light = { nes.ppu.aimBrightness(128, 120) > 0 })
    }

    private fun compare(
        rom: ByteArray,
        region: Region,
        random: Random,
        label: String,
        attachDevices: (Nestlin) -> Unit = {},
    ) {
        val batched = boot(rom, region).also(attachDevices)
        val reference = boot(rom, region).also(attachDevices)
        val batchedAudio = ShortArray(batched.getAudioBufferCapacity())
        val referenceAudio = ShortArray(batchedAudio.size)
        var cycles = 0L
        while (batched.ppu.completedFrames < FRAMES) {
            val budget = if (random.nextInt(4) == 0) 1 + random.nextInt(40) else 1 + random.nextInt(6_000)
            val frames = batched.ppu.completedFrames
            val outcome = runCatching { batched.advance(budget) }
            val advanced = outcome.getOrNull()
            if (advanced == null) {
                val failure = runCatching { repeat(budget) { reference.stepCpuCycle() } }.exceptionOrNull()
                assertEquals(outcome.exceptionOrNull()?.javaClass, failure?.javaClass, "$label after $cycles")
                return
            }
            repeat(advanced) { reference.stepCpuCycle() }
            cycles += advanced
            val context = "$label after $cycles"
            assertEquals(reference.ppu.completedFrames, batched.ppu.completedFrames, context)
            assertArrayEquals(state(reference), state(batched), context)
            val samples = reference.getAudioSamples(referenceAudio)
            assertEquals(samples, batched.getAudioSamples(batchedAudio), context)
            assertArrayEquals(referenceAudio, batchedAudio, context)
            if (batched.ppu.completedFrames != frames) {
                val expected = reference.ppu.publishedFrame.scanlines
                batched.ppu.publishedFrame.scanlines.forEachIndexed { y, row ->
                    assertArrayEquals(expected[y], row, "$context line $y")
                }
            }
        }
    }

    private fun state(nes: Nestlin): ByteArray = ByteArrayOutputStream().also { nes.saveState(it) }.toByteArray()

    private fun boot(rom: ByteArray, region: Region): Nestlin = Nestlin().apply {
        config.rewindEnabled = false
        config.regionOverride = region
        loadBytes(rom, "synthetic")
        powerReset()
    }

    private fun writeProgram(prg: ByteArray, random: Random, mapper: Int) {
        for (bank in prg.indices step BANK) {
            var at = bank
            for (byte in PROLOGUE) prg[at++] = byte.toByte()
            while (at < bank + BANK - 16) at = writeInstruction(prg, at, random, mapper in WORK_RAM_MAPPERS)
            byteArrayOf(0x4C, 0x40, (0x80 + random.nextInt(4) * 0x20).toByte()).copyInto(prg, at)
            for (vector in 0 until 3) {
                prg[bank + BANK - 6 + vector * 2] = if (vector == 1) 0 else 0x40
                prg[bank + BANK - 5 + vector * 2] = (0x80 + random.nextInt(4) * 0x20).toByte()
            }
        }
    }

    private fun writeInstruction(prg: ByteArray, start: Int, random: Random, workRam: Boolean): Int {
        var at = start
        fun emit(vararg bytes: Int) = bytes.forEach { prg[at++] = it.toByte() }
        fun absolute(opcode: Int, address: Int) = emit(opcode, address and 0xFF, address shr 8)
        when (random.nextInt(24)) {
            0 -> emit(0xA9, random.nextInt(0x100))
            1 -> emit(0xA2, random.nextInt(0x100))
            2 -> emit(0xA0, random.nextInt(0x100))
            3, 4 -> absolute(STORES.random(random), PPU_REGISTERS.random(random))
            5 -> absolute(LOADS.random(random), PPU_READS.random(random))
            6 -> absolute(STORES.random(random), 0x4000 + APU_REGISTERS.random(random))
            7 -> absolute(LOADS.random(random), 0x4015 + random.nextInt(3))
            8 -> emit(0x2C, 0x02, 0x20, 0x10, 0xFB)
            9 -> emit(0xCA, 0xD0, 0xFD)
            10 -> absolute(ROM_WRITES.random(random), 0x8000 + random.nextInt(0x8000))
            11 -> emit(BRANCHES.random(random), random.nextInt(-24, 24))
            12, 13 -> emit(ZERO_PAGE.random(random), random.nextInt(0x100))
            14 -> absolute(INDEXED.random(random), 0x0200 + random.nextInt(0x600))
            15 -> absolute(INDEXED_LOADS.random(random), 0x8000 + random.nextInt(0x7F00))
            16 -> absolute(INDEXED_LOADS.random(random), 0x1F80 + random.nextInt(0x100))
            17 -> absolute(INDEXED.random(random), (if (workRam) 0x6000 else 0) + random.nextInt(0x1F00))
            18 -> emit(0x20, 0x40, 0x80 + random.nextInt(4) * 0x20)
            19 -> emit(if (random.nextBoolean()) 0x60 else 0x40)
            20 -> emit(0xE6, 0x10, 0xA5, 0x10, 0xC9, random.nextInt(0x100), 0xD0, 0xF8)
            21 -> if (random.nextInt(12) == 0) emit(random.nextInt(0x100)) else emit(IMPLIED.random(random))
            else -> emit(IMPLIED.random(random))
        }
        return at
    }

    private companion object {
        const val SEEDS = 12
        const val FRAMES = 5L
        const val LONGEST_INSTRUCTION = 8
        val WORK_RAM_MAPPERS = listOf(1, 4, 206)
        const val BANK = 0x2000

        val PROLOGUE = intArrayOf(
            0x58, 0xA9, 0x90, 0x8D, 0x00, 0x20, 0xA9, 0x1E, 0x8D, 0x01, 0x20, 0xA9, 0x0F, 0x8D, 0x15, 0x40,
            0xA2, 0x20, 0x8A, 0x9D, 0x00, 0x02, 0xE8, 0xD0, 0xF9, 0xA9, 0x02, 0x8D, 0x14, 0x40,
        ).copyOf(0x40).also { it.fill(0xEA, 30) }
        val STORES = listOf(0x8D, 0x8E, 0x8C)
        val ROM_WRITES = STORES + STORES + listOf(0xEE, 0x0E, 0x9D)
        val LOADS = listOf(0xAD, 0xAE, 0xAC, 0x2C, 0x0D, 0xCD)
        val PPU_REGISTERS = listOf(0x2000, 0x2001, 0x2003, 0x2004, 0x2005, 0x2005, 0x2006, 0x2006, 0x2007, 0x3FF9)
        val PPU_READS = listOf(0x2002, 0x2002, 0x2004, 0x2007, 0x2000, 0x3FFA)
        val APU_REGISTERS = (0..0x17).toList()
        val BRANCHES = listOf(0x10, 0x30, 0x50, 0x70, 0x90, 0xB0, 0xD0, 0xF0)
        val ZERO_PAGE = listOf(
            0xA5, 0x85, 0xE6, 0xC6, 0x06, 0x46, 0x26, 0x66, 0x65, 0xE5, 0x25, 0x05, 0x45, 0xB5, 0x95, 0xF6, 0xD6,
            0xA1, 0x81, 0xB1, 0x91, 0x61, 0xF1, 0x24, 0xC5, 0xE4, 0xC4, 0xB6, 0x96, 0xB4, 0x94, 0x16, 0x56, 0x36, 0x76,
        )
        val INDEXED = listOf(0xBD, 0x9D, 0xB9, 0x99, 0xFE, 0xDE, 0x1E, 0x5E, 0x3E, 0x7E, 0xAD, 0x8D, 0xEE, 0xCE, 0x0E, 0x4E)
        val INDEXED_LOADS = listOf(0xBD, 0xB9, 0x7D, 0xF9, 0xDD, 0x1D, 0x3D, 0x5D, 0xBC, 0xBE)
        val IMPLIED = listOf(
            0xEA, 0xAA, 0xA8, 0x8A, 0x98, 0xE8, 0xC8, 0xCA, 0x88, 0x48, 0x68, 0x08, 0x28, 0x18, 0x38, 0x58, 0x78,
            0xB8, 0xD8, 0xF8, 0x0A, 0x4A, 0x2A, 0x6A, 0xBA,
        )
    }
}
