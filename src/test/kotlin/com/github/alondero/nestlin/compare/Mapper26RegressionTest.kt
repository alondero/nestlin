package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper26
import org.junit.jupiter.api.Test
import java.nio.file.Path

class Mapper26RegressionTest : MapperRegressionTestBase() {

    private val frameNumber = 60

    private fun esperDream2Rom(): Path = resolveRom(
        "NESTLIN_ESPER_DREAM2_ROM",
        "S:/Media/Nintendo NES/Games/Esper Dream 2 - Aratanaru Tatakai (Japan) (Translated En).nes"
    )

    @Test
    fun `vrc6b prg bank switches during esper dream 2 boot`() {
        assertBankSwitchesDuringBoot(esperDream2Rom(), frameNumber, "prg16", Mapper26::class.java)
    }

    @Test
    @RequiresMesen2
    fun `esper dream 2 chr banks match mesen2 at frame N`() {
        val rom = esperDream2Rom()
        val reportsDir = java.nio.file.Paths.get("build/reports/state-diffs/esper-dream-2-frame-$frameNumber")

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
                    "This is a VRC6b bug — see: ${reportsDir.resolve("diff-report.txt")}"
            )
        }
        println("Esper Dream 2 frame $frameNumber CHR banks: MATCH (8KB across all 8 1KB windows)")
    }
}
