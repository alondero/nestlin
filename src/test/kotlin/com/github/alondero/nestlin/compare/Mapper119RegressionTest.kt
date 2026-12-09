package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper119
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class Mapper119RegressionTest : MapperRegressionTestBase() {

    private fun pinBotRom(): Path = resolveRom(
        "NESTLIN_PIN_BOT_ROM",
        "S:/Media/Nintendo NES/Games/Pin-Bot (USA).nes"
    )

    private fun highSpeedRom(): Path = resolveRom(
        "NESTLIN_HIGH_SPEED_ROM",
        "S:/Media/Nintendo NES/Games/High Speed (USA).nes"
    )

    private val frameNumber = 120

    private val pixelDiffThreshold = 30.0


    @Test
    fun `pin-bot prg bank 6 switches during boot`() {
        assertBankSwitchesDuringBoot(pinBotRom(), frameNumber, "prgBank6", Mapper119::class.java)
    }

    @Test
    @RequiresMesen2
    fun `pin-bot title screen pixel-diff vs mesen2 at frame 120`() {
        val reportsDir = Paths.get("build/reports/screenshot-diffs/pin-bot-frame-$frameNumber")
        Files.createDirectories(reportsDir)
        val nestlinPng = reportsDir.resolve("nestlin.png")
        val mesen2Png = reportsDir.resolve("mesen2.png")
        val diffPng = reportsDir.resolve("diff.png")

        NestlinHeadlessRunner.captureFrame(pinBotRom(), frameNumber, nestlinPng)
        Mesen2ReferenceRunner.captureFrame(pinBotRom(), frameNumber, mesen2Png)

        val result = diff(nestlinPng, mesen2Png, pixelDiffThreshold)
        println(
            "pin-bot frame $frameNumber pixel-diff: " +
                "${result.matchPercentage.toInt()}% match " +
                "(${result.mismatchedPixels}/${result.totalPixels} pixels differ) " +
                "firstMismatch=${result.firstMismatch}"
        )

        if (!result.match) {
            writeDiffImage(nestlinPng, mesen2Png, diffPng)
            throw org.opentest4j.AssertionFailedError(
                "Pin-Bot title screen diverged from Mesen2 oracle at frame $frameNumber: " +
                    "${result.mismatchedPixels}/${result.totalPixels} pixels differ " +
                    "(${result.matchPercentage}% match, threshold ${100.0 - pixelDiffThreshold}%). " +
                    "See diff at: $diffPng"
            )
        }
    }


    @Test
    fun `high speed prg bank 6 switches during boot`() {
        assertBankSwitchesDuringBoot(highSpeedRom(), frameNumber, "prgBank6", Mapper119::class.java)
    }

    @Test
    @RequiresMesen2
    fun `high speed title screen pixel-diff vs mesen2 at frame 120`() {
        val reportsDir = Paths.get("build/reports/screenshot-diffs/high-speed-frame-$frameNumber")
        Files.createDirectories(reportsDir)
        val nestlinPng = reportsDir.resolve("nestlin.png")
        val mesen2Png = reportsDir.resolve("mesen2.png")
        val diffPng = reportsDir.resolve("diff.png")

        NestlinHeadlessRunner.captureFrame(highSpeedRom(), frameNumber, nestlinPng)
        Mesen2ReferenceRunner.captureFrame(highSpeedRom(), frameNumber, mesen2Png)

        val result = diff(nestlinPng, mesen2Png, pixelDiffThreshold)
        println(
            "high-speed frame $frameNumber pixel-diff: " +
                "${result.matchPercentage.toInt()}% match " +
                "(${result.mismatchedPixels}/${result.totalPixels} pixels differ) " +
                "firstMismatch=${result.firstMismatch}"
        )

        if (!result.match) {
            writeDiffImage(nestlinPng, mesen2Png, diffPng)
            throw org.opentest4j.AssertionFailedError(
                "High Speed title screen diverged from Mesen2 oracle at frame $frameNumber: " +
                    "${result.mismatchedPixels}/${result.totalPixels} pixels differ " +
                    "(${result.matchPercentage}% match, threshold ${100.0 - pixelDiffThreshold}%). " +
                    "See diff at: $diffPng"
            )
        }
    }
}