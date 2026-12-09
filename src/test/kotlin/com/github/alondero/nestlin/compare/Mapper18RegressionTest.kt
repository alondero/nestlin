package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.gamepak.Mapper18
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class Mapper18RegressionTest : MapperRegressionTestBase() {

    private fun magicalKidsAdventureRom(): Path = resolveRom(
        "NESTLIN_JALECO_SS880006_ROM",
        "S:/Media/Nintendo NES/Games/Jajamaru Gekimaden - Maboroshi no Kinmajou (Japan) (Translated En).nes"
    )

    @Test
    fun `prg bank switches during jajamaru gekimaden boot`() {
        val rom = magicalKidsAdventureRom()
        val reportsDir = Paths.get("build/reports/state-diffs/jajamaru-gekimaden-bank-guard")
        Files.createDirectories(reportsDir)
        val nestlinState = NestlinStateCapturer.captureState(rom, 60)
        val mesen2State = Mesen2StateCapturer.captureState(rom, 60)
        val fullDiff = StateComparator.compare(nestlinState, mesen2State)
        StateComparator.writeReport(fullDiff, nestlinState, mesen2State, reportsDir.resolve("diff-report.txt"))
        val bankTrace = mutableListOf<Int>()
        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(rom)
        }
        nestlin.powerReset()
        nestlin.addFrameListener(object : com.github.alondero.nestlin.ui.FrameListener {
            override fun frameUpdated(frame: com.github.alondero.nestlin.ppu.Frame) {
                val mapper = nestlin.memory.mapper
                if (mapper is Mapper18) bankTrace.add(mapper.snapshot()?.banks?.get("prgBank0") ?: -1)
                if (bankTrace.size >= 30) nestlin.stop()
            }
        })
        nestlin.start()
        org.junit.jupiter.api.Assertions.assertTrue(
            bankTrace.toSet().size > 1,
            "Mapper18 prgBank0 never changed during 30-frame boot (trace=$bankTrace) — " +
                "the bank-select register may not be wired."
        )
    }

    @Test
    @RequiresMesen2
    fun `magical kid's adventure opening sequence matches mesen2 at frame 60`() {
        val rom = magicalKidsAdventureRom()
        val frameNumber = 60
        val reportsDir = Paths.get("build/reports/screenshot-diffs/jajamaru-gekimaden-frame-$frameNumber")
        Files.createDirectories(reportsDir)
        val nestlinPng = reportsDir.resolve("nestlin.png")
        val mesen2Png = reportsDir.resolve("mesen2.png")
        val diffPng = reportsDir.resolve("diff.png")

        // Both helpers write PNGs (handled by the project's standard infra).
        NestlinHeadlessRunner.captureFrame(rom, frameNumber, nestlinPng)
        Mesen2ReferenceRunner.captureFrame(rom, frameNumber, mesen2Png)

        val result = diff(nestlinPng, mesen2Png, threshold = 5.0)
        println(
            "jajamaru-gekimaden frame $frameNumber pixel-diff: " +
                "${result.matchPercentage.toInt()}% match " +
                "(${result.mismatchedPixels}/${result.totalPixels} pixels differ) " +
                "firstMismatch=${result.firstMismatch}"
        )

        if (!result.match) {
            writeDiffImage(nestlinPng, mesen2Png, diffPng)
            throw org.opentest4j.AssertionFailedError(
                "JALECO PRESENTS opening sequence diverged from Mesen2 oracle at frame $frameNumber: " +
                    "${result.mismatchedPixels}/${result.totalPixels} pixels differ " +
                    "(${result.matchPercentage}% match, threshold 95%). " +
                    "See diff at: $diffPng"
            )
        }
    }
}
