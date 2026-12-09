package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper22
import org.junit.jupiter.api.Test
import java.nio.file.Path

class Mapper22RegressionTest : MapperRegressionTestBase() {

    private val frameNumber = 60

    private fun twinbee3Rom(): Path = resolveRom(
        "NESTLIN_TWINBEE3_ROM",
        "S:/Media/Nintendo NES/Games/TwinBee 3 - Poko Poko Daimaou (Japan) (Translated En).nes"
    )

    @Test
    fun `vrc2a prg bank switches during TwinBee 3 boot`() {
        assertBankSwitchesDuringBoot(twinbee3Rom(), frameNumber, "prg0", Mapper22::class.java)
    }

    @Test
    @RequiresMesen2
    fun `TwinBee 3 chr banks match mesen2 at frame N`() {
        val rom = twinbee3Rom()
        val reportsDir = java.nio.file.Paths.get("build/reports/state-diffs/twinbee3-frame-$frameNumber")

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
                    "This is a VRC2a bug — see: ${reportsDir.resolve("diff-report.txt")}"
            )
        }
        println("TwinBee 3 frame $frameNumber CHR banks: MATCH (8KB across all 8 1KB windows)")
    }
}