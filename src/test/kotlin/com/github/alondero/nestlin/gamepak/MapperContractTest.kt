package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.testGamePak
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.random.Random

class MapperContractTest {

    private data class Board(val mapper: Int, val prgKb: Int, val chrKb: Int) {
        fun create(): Mapper = testGamePak {
            mapper = this@Board.mapper
            prgKb = this@Board.prgKb
            chrKb = this@Board.chrKb
            Random(1).nextBytes(prg)
            Random(2).nextBytes(chr)
        }.createMapper()
    }

    @TestFactory
    fun `any register traffic is safe and save states capture all behaviour`(): List<DynamicTest> =
        dispatchedMappers().flatMap { id ->
            BOARD_SIZES.map { (prg, chr) ->
                dynamicTest("mapper $id, ${prg}K PRG, ${chr}K CHR") { exerciseSaveState(Board(id, prg, chr)) }
            }
        }

    private fun exerciseSaveState(board: Board) {
        val original = board.create()
        val traffic = Random(board.mapper)
        repeat(TRAFFIC_STEPS) { step(original, traffic) }

        val saved = ByteArrayOutputStream().also { original.saveState(DataOutputStream(it)) }.toByteArray()
        val restored = board.create()
        val input = ByteArrayInputStream(saved)
        restored.loadState(DataInputStream(input))
        assertEquals(0, input.available(), "loadState left unread bytes")
        restored.dataBus = original.dataBus

        val futureSeed = traffic.nextInt()
        val originalFuture = Random(futureSeed)
        val restoredFuture = Random(futureSeed)
        repeat(OBSERVED_ROUNDS) { round ->
            assertEquals(observe(original), observe(restored), "restored mapper diverged after round $round")
            repeat(STEPS_PER_ROUND) {
                step(original, originalFuture)
                step(restored, restoredFuture)
            }
        }
    }

    private fun step(mapper: Mapper, random: Random) {
        val value = random.nextInt(256).toByte()
        when (random.nextInt(8)) {
            0 -> mapper.cpuWrite(random.nextInt(0x4100, 0x8000), value)
            1, 2, 3 -> mapper.cpuWrite(0x8000 or (random.nextInt(8) shl 12) or random.nextInt(4), value)
            4 -> mapper.cpuWrite(random.nextInt(0x8000, 0x10000), value)
            5 -> mapper.ppuWrite(random.nextInt(0x2000), value)
            6 -> mapper.ppuRead(random.nextInt(0x2000))
            else -> {
                mapper.notifyA12Edge(false)
                mapper.notifyA12Edge(true)
            }
        }
        repeat(random.nextInt(4)) { mapper.tickCpuCycle() }
    }

    private fun observe(mapper: Mapper): List<Any?> = buildList {
        for (address in 0x6000..0xFFFF step 0x0355) add(mapper.cpuPeek(address))
        for (address in 0x0000..0x1FFF step 0x0155) add(mapper.ppuRead(address))
        add(mapper.currentMirroring())
        add(mapper.isIrqPending())
    }

    @Test
    fun `undriven expansion reads return the open bus`() {
        val offenders = dispatchedMappers().filter { id ->
            val mapper = Board(id, 32, 8).create()
            mapper.dataBus = 0x5A
            mapper.cpuRead(0x5000) != 0x5A.toByte()
        }.toSet()
        assertEquals(
            OPEN_BUS_BASELINE,
            offenders,
            "Reads the board does not drive must return dataBus; 0 decodes as BRK and derails boot. " +
                "Fix new offenders; delete fixed ids from OPEN_BUS_BASELINE.",
        )
    }

    @Test
    fun `a mapper clocks its IRQ from PPU A12 or CPU cycles, not both`() {
        val both = sources().filter { (_, text) ->
            "override fun notifyA12Edge" in text && "override fun tickCpuCycle" in text
        }.keys
        assertEquals(
            DUAL_CLOCK_BOARDS,
            both,
            "Only boards whose hardware selects between both clocks may override both hooks.",
        )
    }

    @Test
    fun `every mapper has a unit test that drives it`() {
        val tests = Files.walk(Paths.get("src/test/kotlin")).use { paths ->
            paths.filter { it.name.endsWith("Test.kt") && it.name != "MapperContractTest.kt" }
                .map { it.readText() }.toList()
        }
        val untested = dispatchedMappers().filter { id ->
            val reference = Regex("""\bMapper$id\(|\bmapper\s*=\s*$id\b|as Mapper$id\b""")
            tests.none { reference.containsMatchIn(it) }
        }
        assertEquals(UNTESTED_BASELINE, untested, "Every new mapper needs its own register, banking and IRQ tests.")
    }

    private fun sources(): Map<String, String> =
        Files.list(GAMEPAK).use { paths -> paths.filter { it.name.endsWith(".kt") && it.name != "Mapper.kt" }.toList() }
            .associate { it.name.removeSuffix(".kt") to it.readText() }

    private fun dispatchedMappers(): List<Int> {
        val ids = Regex("""(?m)^\s+(\d+)\s+->\s+Mapper\d+\(""").findAll(GAMEPAK.resolve("GamePak.kt").readText())
            .map { it.groupValues[1].toInt() }.toList()
        assertTrue(ids.size > 30, "mapper dispatch table not found")
        return ids
    }

    private companion object {
        val GAMEPAK = Paths.get("src/main/kotlin/com/github/alondero/nestlin/gamepak")
        val BOARD_SIZES = listOf(16 to 8, 32 to 0, 256 to 128)
        const val TRAFFIC_STEPS = 1500
        const val OBSERVED_ROUNDS = 6
        const val STEPS_PER_ROUND = 120
        val UNTESTED_BASELINE = listOf(5)
        val DUAL_CLOCK_BOARDS = setOf("Mapper64")
        val OPEN_BUS_BASELINE = setOf(
            0, 1, 2, 3, 4, 5, 7, 9, 10, 11, 16, 18, 19, 21, 22, 23, 25, 30, 33, 34, 64, 65, 66, 69, 71, 119, 153, 206,
        )
    }
}
