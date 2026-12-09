package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper34
import org.junit.jupiter.api.Test
import java.nio.file.Path

class Mapper34RegressionTest : MapperRegressionTestBase() {

    private val frameNumber = 60

    private fun deadlyTowersRom(): Path = resolveRom(
        "NESTLIN_DEADLY_TOWERS_ROM",
        "S:/Media/Nintendo NES/Games/Deadly Towers (USA).nes"
    )

    private fun impossibleMissionIiRom(): Path = resolveRom(
        "NESTLIN_IMPOSSIBLE_MISSION_II_ROM",
        "S:/Media/Nintendo NES/Games/Impossible Mission II (USA) (Unl).nes"
    )


    @Test
    fun `BNROM prg bank switches during Deadly Towers boot`() {
        assertBankSwitchesDuringBoot(deadlyTowersRom(), frameNumber, "prgBank", Mapper34::class.java)
    }

    @Test
    @RequiresMesen2
    fun `Deadly Towers chr banks match mesen2 at frame N`() {
        val rom = deadlyTowersRom()
        val reportsDir = java.nio.file.Paths.get("build/reports/state-diffs/deadly-towers-frame-$frameNumber")

        val nestlinState = NestlinStateCapturer.captureState(rom, frameNumber)
        val mesen2State = Mesen2StateCapturer.captureState(rom, frameNumber)

        java.nio.file.Files.createDirectories(reportsDir)
        val fullDiff = StateComparator.compare(nestlinState, mesen2State)
        StateComparator.writeReport(fullDiff, nestlinState, mesen2State, reportsDir.resolve("diff-report.txt"))

        val chrDiffs = nestlinState.chr.indices.filter {
            nestlinState.chr[it] != mesen2State.chr[it]
        }
        if (chrDiffs.isNotEmpty()) {
            val sample = chrDiffs.take(8).joinToString(", ") {
                "[0x%04X] N=0x%02X M=0x%02X".format(it, nestlinState.chr[it], mesen2State.chr[it])
            }
            throw org.opentest4j.AssertionFailedError(
                "CHR banks diverged from Mesen2 oracle in ${chrDiffs.size} byte(s): $sample\n" +
                    "This is a BNROM CHR-banking bug — see: ${reportsDir.resolve("diff-report.txt")}"
            )
        }
        println("Deadly Towers frame $frameNumber CHR banks: MATCH (8KB BNROM CHR window)")
    }


    @Test
    fun `NINA-001 chr bank 1 switches during Impossible Mission II boot`() {
        assertBankSwitchesDuringBoot(
            impossibleMissionIiRom(),
            frameNumber,
            "chrBank1",
            Mapper34::class.java
        )
    }

    @Test
    @RequiresMesen2
    fun `Impossible Mission II chr banks match mesen2 at frame N`() {
        val rom = impossibleMissionIiRom()
        val reportsDir = java.nio.file.Paths.get("build/reports/state-diffs/impossible-mission-ii-frame-$frameNumber")

        val nestlinState = NestlinStateCapturer.captureState(rom, frameNumber)
        val mesen2State = Mesen2StateCapturer.captureState(rom, frameNumber)

        java.nio.file.Files.createDirectories(reportsDir)
        val fullDiff = StateComparator.compare(nestlinState, mesen2State)
        StateComparator.writeReport(fullDiff, nestlinState, mesen2State, reportsDir.resolve("diff-report.txt"))

        val chrDiffs = nestlinState.chr.indices.filter {
            nestlinState.chr[it] != mesen2State.chr[it]
        }
        if (chrDiffs.isNotEmpty()) {
            val sample = chrDiffs.take(8).joinToString(", ") {
                "[0x%04X] N=0x%02X M=0x%02X".format(it, nestlinState.chr[it], mesen2State.chr[it])
            }
            throw org.opentest4j.AssertionFailedError(
                "CHR banks diverged from Mesen2 oracle in ${chrDiffs.size} byte(s): $sample\n" +
                    "This is a NINA-001 CHR-banking bug — see: ${reportsDir.resolve("diff-report.txt")}"
            )
        }
        println("Impossible Mission II frame $frameNumber CHR banks: MATCH (two 4KB NINA-001 windows)")
    }
}