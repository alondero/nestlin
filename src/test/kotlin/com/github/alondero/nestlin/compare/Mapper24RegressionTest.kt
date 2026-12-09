package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper24
import org.junit.jupiter.api.Test
import java.nio.file.Path

class Mapper24RegressionTest : MapperRegressionTestBase() {

    private val frameNumber = 60

    private fun akumajouRom(): Path = resolveRom(
        "NESTLIN_AKUMAJOU_DENSETSU_ROM",
        "S:/Media/Nintendo NES/Games/Akumajou Densetsu (Japan).nes"
    )

    @Test
    fun `vrc6a prg bank switches during akumajou densetsu boot`() {
        assertBankSwitchesDuringBoot(akumajouRom(), frameNumber, "prg16", Mapper24::class.java)
    }

    @Test
    @RequiresMesen2
    fun `akumajou densetsu chr banks match mesen2 at frame N`() {
        val rom = akumajouRom()
        val reportsDir = java.nio.file.Paths.get("build/reports/state-diffs/akumajou-densetsu-frame-$frameNumber")

        val nestlinState = NestlinStateCapturer.captureState(rom, frameNumber)
        val mesen2State = Mesen2StateCapturer.captureState(rom, frameNumber)

        java.nio.file.Files.createDirectories(reportsDir)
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
                    "This is a VRC6a bug — see: ${reportsDir.resolve("diff-report.txt")}"
            )
        }
        println("Akumajou Densetsu frame $frameNumber CHR banks: MATCH (8KB across all 8 1KB windows)")
    }
}
