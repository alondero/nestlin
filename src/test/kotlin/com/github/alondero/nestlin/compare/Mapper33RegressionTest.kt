package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper33
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@org.junit.jupiter.api.Tag("mesen")
class Mapper33RegressionTest {

    private val frameNumber = 60

    private fun donDokoDonRom(): Path {
        val override = System.getenv("NESTLIN_DON_DOKO_DON_ROM")
        if (override != null && override.isNotBlank()) return Paths.get(override)
        return Paths.get("S:/Media/Nintendo NES/Games/Don Doko Don (Japan).nes")
    }

    @Test
    fun `tc0190 prg banks move during don doko don boot`() {
        val rom = donDokoDonRom()
        assumeTrue(Files.exists(rom), "Don Doko Don ROM not found at $rom")

        val nestlin = com.github.alondero.nestlin.Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(rom)
        }
        nestlin.powerReset()
        val mapper = nestlin.memory.mapper as? Mapper33
            ?: error("Expected Mapper33 for Don Doko Don; got ${nestlin.memory.mapper?.javaClass?.simpleName}")

        val banks0Seen = linkedSetOf<Int>()
        val banks1Seen = linkedSetOf<Int>()
        var frameCount = 0
        nestlin.addFrameListener(object : com.github.alondero.nestlin.ui.FrameListener {
            override fun frameUpdated(frame: com.github.alondero.nestlin.ppu.Frame) {
                val snap = mapper.snapshot()
                banks0Seen.add(snap.banks["prgBank0"] ?: -1)
                banks1Seen.add(snap.banks["prgBank1"] ?: -1)
                if (++frameCount >= frameNumber) nestlin.stop()
            }
        })
        nestlin.start()

        Assertions.assertTrue(
            banks0Seen.size > 1 || banks1Seen.size > 1,
            "TC0190 PRG banks never changed during boot " +
                "(prgBank0 seen: $banks0Seen, prgBank1 seen: $banks1Seen) — " +
                "the \$8000/\$8001 bank-select registers may not be wired."
        )
    }

    @Test
    fun `don doko don chr banks match mesen2 at frame N`() {
        val rom = donDokoDonRom()
        assumeTrue(Files.exists(rom), "Don Doko Don ROM not found at $rom")
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")

        val reportsDir = Paths.get("build/reports/state-diffs/don-doko-don-frame-$frameNumber")

        val nestlinState = NestlinStateCapturer.captureState(rom, frameNumber)
        val mesen2State = Mesen2StateCapturer.captureState(rom, frameNumber)

        Files.createDirectories(reportsDir)
        Files.writeString(reportsDir.resolve("nestlin-state.json"), nestlinState.toJson())
        Files.writeString(reportsDir.resolve("mesen2-state.json"), mesen2State.toJson())
        val fullDiff = StateComparator.compare(nestlinState, mesen2State)
        StateComparator.writeReport(fullDiff, nestlinState, mesen2State, reportsDir.resolve("diff-report.txt"))

        val chrDiffs = (nestlinState.chr.indices).filter {
            nestlinState.chr[it] != mesen2State.chr[it]
        }
        if (chrDiffs.isNotEmpty()) {
            val sample = chrDiffs.take(8).joinToString(", ") {
                "[0x%04X] N=0x%02X M=0x%02X".format(it, nestlinState.chr[it], mesen2State.chr[it])
            }
            throw org.opentest4j.AssertionFailedError(
                "CHR banks diverged from Mesen2 oracle in ${chrDiffs.size} byte(s): $sample\n" +
                    "This is a mapper bug — see: ${reportsDir.resolve("diff-report.txt")}"
            )
        }
        println("Don Doko Don frame $frameNumber CHR banks: MATCH (8KB across all 8 1KB windows)")
    }
}
