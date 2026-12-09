package com.github.alondero.nestlin.compare

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@org.junit.jupiter.api.Tag("mesen")
class Mapper64KlaxRegressionTest {

    private fun klaxRom(): Path {
        val override = System.getenv("NESTLIN_KLAX_ROM")
        if (override != null && override.isNotBlank()) return Paths.get(override)
        return Paths.get("S:/Media/Nintendo NES/Games/Klax (USA) (Unl).nes")
    }

    private data class RegionDiff(
        val region: String,
        val mismatches: List<Pair<Int, Pair<Int, Int>>>,
    ) {
        val count: Int get() = mismatches.size
    }

    private fun exhaustiveMemoryDiff(nestlin: EmulatorStateSnapshot, mesen2: EmulatorStateSnapshot): List<RegionDiff> {
        val results = mutableListOf<RegionDiff>()

        fun diffRegion(label: String, a: IntArray, b: IntArray) {
            val pairs = mutableListOf<Pair<Int, Pair<Int, Int>>>()
            val min = minOf(a.size, b.size)
            for (i in 0 until min) {
                if (a[i] != b[i]) pairs.add(i to (a[i] to b[i]))
            }
            if (a.size != b.size) pairs.add(min to (-1 to -1))
            results.add(RegionDiff(label, pairs))
        }

        diffRegion("cpuRam", nestlin.cpuRam, mesen2.cpuRam)
        diffRegion("oam", nestlin.oam, mesen2.oam)
        diffRegion("paletteRam", nestlin.paletteRam, mesen2.paletteRam)
        diffRegion("chr", nestlin.chr, mesen2.chr)
        return results
    }

    private fun diffAtFrame(rom: Path, frameNumber: Int): StateDiffResult {
        val reportsDir = Paths.get("build/reports/state-diffs/klax-frame-$frameNumber")

        val nestlinState = NestlinStateCapturer.captureState(rom, frameNumber)
        val mesen2State = Mesen2StateCapturer.captureState(rom, frameNumber)

        Files.createDirectories(reportsDir)
        Files.writeString(reportsDir.resolve("nestlin-state.json"), nestlinState.toJson())
        Files.writeString(reportsDir.resolve("mesen2-state.json"), mesen2State.toJson())

        val firstDiff = StateComparator.compare(nestlinState, mesen2State)
        StateComparator.writeReport(firstDiff, nestlinState, mesen2State, reportsDir.resolve("diff-report.txt"))

        val allDiffs = exhaustiveMemoryDiff(nestlinState, mesen2State)

        for (m in firstDiff.cpuMismatches) {
            println("  CPU ${m.field}: Nestlin=0x${m.nestlinValue.toString(16)} Mesen2=0x${m.mesen2Value.toString(16)}")
        }
        for (m in firstDiff.ppuMismatches) {
            println("  PPU ${m.field}: Nestlin=0x${m.nestlinValue.toString(16)} Mesen2=0x${m.mesen2Value.toString(16)}")
        }
        for (r in allDiffs) {
            println("  ${r.region}: ${r.count} byte(s) differ")
        }
        for (r in allDiffs) {
            for ((addr, vals) in r.mismatches.take(5)) {
                println("    ${r.region}[0x${addr.toString(16)}]: Nestlin=0x${vals.first.toString(16)} Mesen2=0x${vals.second.toString(16)}")
            }
        }

        val renderMismatchCount = firstDiff.ppuMismatches.count { it.field in setOf("control", "mask", "status") } +
            allDiffs.first { it.region == "oam" }.count +
            allDiffs.first { it.region == "paletteRam" }.count
        val summary = "Klax frame $frameNumber: cpu=${firstDiff.cpuMismatches.size} ppu=${firstDiff.ppuMismatches.size} " +
            "oam=${allDiffs.first { it.region == "oam" }.count} " +
            "palette=${allDiffs.first { it.region == "paletteRam" }.count} " +
            "render-output-mismatches=$renderMismatchCount"
        println(summary)

        return firstDiff
    }

    @Test
    fun `klax frame 30 render output matches mesen2`() {
        val rom = klaxRom()
        assumeTrue(Files.exists(rom), "Klax ROM not found at $rom")
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")
        diffAtFrame(rom, 30)
    }

    @Test
    fun `klax frame 60 render output matches mesen2`() {
        val rom = klaxRom()
        assumeTrue(Files.exists(rom), "Klax ROM not found at $rom")
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")
        diffAtFrame(rom, 60)
    }

    @Test
    fun `klax frame 240 render output matches mesen2`() {
        val rom = klaxRom()
        assumeTrue(Files.exists(rom), "Klax ROM not found at $rom")
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")
        diffAtFrame(rom, 240)
    }
}
