package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.compare.Mesen2StateCapturer
import com.github.alondero.nestlin.compare.NestlinStateCapturer
import com.github.alondero.nestlin.compare.StateComparator
import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ui.FrameListener
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class Mapper16RealGameBootTest {

    private fun crayonShinChanRom(): Path {
        val override = System.getenv("NESTLIN_CRAYON_SHINCHAN_ROM")
        if (override != null && override.isNotBlank()) return Paths.get(override)
        return Paths.get("S:/Media/Nintendo NES/Games/Crayon Shin-chan - Ora to Poi Poi (Japan).nes")
    }

    private fun dragonBallRom(): Path {
        val override = System.getenv("NESTLIN_DRAGON_BALL_ROM")
        if (override != null && override.isNotBlank()) return Paths.get(override)
        return Paths.get("S:/Media/Nintendo NES/Games/Dragon Ball - Daimaou Fukkatsu (Japan) (Translated En).nes")
    }

    private fun bootIndicatesProgress(rom: Path, label: String) {
        assumeTrue(Files.exists(rom), "$label ROM not found at $rom")

        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(rom)
        }
        nestlin.powerReset()
        val mapper = nestlin.memory.mapper as Mapper16

        val prgBankHistory = mutableListOf<Int>()
        val chrBankHistory = mutableListOf<Int>()
        val instructionCountAtStart = nestlin.cpu.getInstructionCount()
        var lastSeenInstructionCount = instructionCountAtStart
        var frameCount = 0
        val maxFrames = 240

        nestlin.addFrameListener(object : FrameListener {
            override fun frameUpdated(f: Frame) {
                val snap = mapper.snapshot()
                prgBankHistory += snap.banks["prgBank"] ?: -1
                chrBankHistory += snap.banks["chrBank0"] ?: -1
                lastSeenInstructionCount = nestlin.cpu.getInstructionCount()
                if (++frameCount >= maxFrames) nestlin.stop()
            }
        })
        nestlin.start()

        val totalInstructions = lastSeenInstructionCount - instructionCountAtStart
        val prgDistinct = prgBankHistory.toSet()
        val chrDistinct = chrBankHistory.toSet()
        val prgWrites = prgBankHistory.zipWithNext().count { (a, b) -> a != b } +
            (if (prgBankHistory.firstOrNull() != 0) 1 else 0)
        val progress = "PRG banks seen (240 frames): $prgDistinct; CHR banks: $chrDistinct size ${chrDistinct.size}; total instructions: $totalInstructions"
        println("$label boot $progress")

        Assertions.assertTrue(chrDistinct.size > 1 || chrDistinct.contains(0).not()
        , "$label never wrote to the CHR register ($progress) — the register window is not wired")
        Assertions.assertTrue(totalInstructions > 200_000
        , "$label barely ran ($progress) — game is stuck")
    }

    @Test
    fun `crayon shin-chan boot runs through mapper setup`() {
        bootIndicatesProgress(crayonShinChanRom(), "Crayon Shin-chan")
    }

    @Test
    fun `dragon ball boot runs through mapper setup`() {
        bootIndicatesProgress(dragonBallRom(), "Dragon Ball")
    }


    @Test
    fun `crayon shin-chan state diff against mesen2 (best-effort)`() {
        maybeRunMesen2Diff(crayonShinChanRom(), "Crayon Shin-chan", 300)
    }

    @Test
    fun `dragon ball state diff against mesen2 (best-effort)`() {
        maybeRunMesen2Diff(dragonBallRom(), "Dragon Ball", 300)
    }

    private fun maybeRunMesen2Diff(rom: Path, label: String, frameNumber: Int) {
        assumeTrue(Files.exists(rom), "$label ROM not found at $rom")
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")
        if (System.getenv("NESTLIN_RUN_MESEN2_DIFF")?.toBooleanStrictOrNull() != true) {
            println("Skipping byte-diff for $label (set NESTLIN_RUN_MESEN2_DIFF=1 to enable)")
            return
        }
        val reportsDir = Paths.get("build/reports/state-diffs/${label.lowercase().replace(" ", "-")}-frame-$frameNumber")
        Files.createDirectories(reportsDir)
        val nestlinState = NestlinStateCapturer.captureState(rom, frameNumber)
        val mesen2State = Mesen2StateCapturer.captureState(rom, frameNumber)
        Files.writeString(reportsDir.resolve("nestlin-state.json"), nestlinState.toJson())
        Files.writeString(reportsDir.resolve("mesen2-state.json"), mesen2State.toJson())
        val fullDiff = StateComparator.compare(nestlinState, mesen2State)
        StateComparator.writeReport(fullDiff, nestlinState, mesen2State, reportsDir.resolve("diff-report.txt"))
        println("See $reportsDir/diff-report.txt for $label frame $frameNumber")
    }
}
