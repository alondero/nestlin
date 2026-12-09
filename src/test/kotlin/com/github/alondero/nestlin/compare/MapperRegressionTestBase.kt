package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.testutil.failTest
import com.github.alondero.nestlin.ui.FrameListener
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@Tag("mesen")
abstract class MapperRegressionTestBase {

    protected fun resolveRom(envVar: String, defaultPath: String): Path {
        val override = System.getenv(envVar)
        val rom = if (!override.isNullOrBlank()) Paths.get(override) else Paths.get(defaultPath)
        assumeTrue(Files.exists(rom), "ROM not found at $rom (override with $envVar)")
        return rom
    }

    protected fun assertBankSwitchesDuringBoot(rom: Path, frames: Int, bankKey: String, mapperClass: Class<*>) {
        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(rom)
        }
        nestlin.powerReset()
        val mapper = nestlin.memory.mapper
        if (!mapperClass.isInstance(mapper)) {
            error("Expected ${mapperClass.simpleName} for $rom; got ${mapper?.javaClass?.simpleName}")
        }

        val banksSeen = linkedSetOf<Int>()
        var frameCount = 0
        nestlin.addFrameListener(object : FrameListener {
            override fun frameUpdated(frame: Frame) {
                banksSeen.add(mapper!!.snapshot()?.banks?.get(bankKey) ?: -1)
                if (++frameCount >= frames) nestlin.stop()
            }
        })
        nestlin.start()

        Assertions.assertTrue(
            banksSeen.size > 1,
            "${mapperClass.simpleName} bank '$bankKey' never changed during boot " +
                "(banks seen: $banksSeen) — the bank-select register may not be wired."
        )
    }

    protected fun assertRenderOutputMatchesMesen2(rom: Path, frame: Int, reportName: String) {
        val reportsDir = Paths.get("build/reports/state-diffs/$reportName-frame-$frame")

        val nestlinState = NestlinStateCapturer.captureState(rom, frame)
        val mesen2State = Mesen2StateCapturer.captureState(rom, frame)

        Files.createDirectories(reportsDir)
        val fullDiff = StateComparator.compare(nestlinState, mesen2State)
        StateComparator.writeReport(fullDiff, nestlinState, mesen2State, reportsDir.resolve("diff-report.txt"))
        val divergence = DivergenceLocalizer.report(nestlinState, mesen2State, reportsDir)

        val problems = mutableListOf<String>()
        fun cmpArray(name: String, a: IntArray, b: IntArray) {
            if (a.size != b.size) { problems += "$name size ${a.size} != ${b.size}"; return }
            val diffs = a.indices.filter { a[it] != b[it] }
            if (diffs.isNotEmpty()) {
                val sample = diffs.take(8).joinToString(", ") {
                    "[$it] N=0x%02X M=0x%02X".format(a[it], b[it])
                }
                problems += "$name differs in ${diffs.size} byte(s): $sample"
            }
        }
        fun cmpReg(name: String, n: Int, m: Int) {
            if (n != m) problems += "$name: Nestlin=0x%02X Mesen2=0x%02X".format(n, m)
        }

        cmpArray("OAM", nestlinState.oam, mesen2State.oam)
        cmpArray("paletteRam", nestlinState.paletteRam, mesen2State.paletteRam)
        cmpReg("PPUCTRL", nestlinState.ppuRegisters.controller, mesen2State.ppuRegisters.controller)
        cmpReg("PPUMASK", nestlinState.ppuRegisters.mask, mesen2State.ppuRegisters.mask)

        println("$reportName frame $frame render-output: ${if (problems.isEmpty()) "MATCH" else "MISMATCH"}")
        if (problems.isNotEmpty()) {
            val failMessage = "Render output diverged from Mesen2 oracle:\n  " +
                problems.joinToString("\n  ") +
                (if (divergence.classifications.isNotEmpty())
                    "\nLIKELY CAUSE:\n  " + divergence.classifications.joinToString("\n  ")
                 else "") +
                "\nSee: ${reportsDir.resolve("divergence-report.txt")}"
            failTest(failMessage)
        }
    }

    protected fun assertChrMatchesMesen2(rom: Path, frame: Int, reportName: String) {
        val reportsDir = Paths.get("build/reports/state-diffs/$reportName-frame-$frame")

        val nestlinState = NestlinStateCapturer.captureState(rom, frame)
        val mesen2State = Mesen2StateCapturer.captureState(rom, frame)

        Files.createDirectories(reportsDir)
        val fullDiff = StateComparator.compare(nestlinState, mesen2State)
        StateComparator.writeReport(fullDiff, nestlinState, mesen2State, reportsDir.resolve("diff-report.txt"))
        DivergenceLocalizer.report(nestlinState, mesen2State, reportsDir)

        val chrDiffs = nestlinState.chr.indices.filter {
            nestlinState.chr[it] != mesen2State.chr[it]
        }
        if (chrDiffs.isNotEmpty()) {
            val sample = chrDiffs.take(8).joinToString(", ") {
                "[0x%04X] N=0x%02X M=0x%02X".format(it, nestlinState.chr[it], mesen2State.chr[it])
            }
            val diffPath = reportsDir.resolve("diff-report.txt").toString()
            val message = "CHR diverged from Mesen2 oracle in " + chrDiffs.size + " byte(s): " + sample + " | " + diffPath
            failTest(message)
        }
        println("$reportName frame $frame CHR: MATCH")
    }
}
