package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper113
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@RequiresMesen2
class Mapper113RegressionTest {

    private val frameNumber = 60

    private fun mindBlowerPakRom(): Path {
        val override = System.getenv("NESTLIN_MIND_BLOWER_PAK_ROM")
        if (!override.isNullOrBlank()) return Paths.get(override)
        return Paths.get("S:/Media/Nintendo NES/Games/Mind Blower Pak (Australia) (Unl).nes")
    }

    @Test
    fun `hes ntd-8 prg and chr banks move during mind blower pak boot`() {
        val rom = mindBlowerPakRom()
        assumeTrue(Files.exists(rom), "Mind Blower Pak ROM not found at $rom")

        val nestlin = com.github.alondero.nestlin.Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(rom)
        }
        nestlin.powerReset()
        val mapper = nestlin.memory.mapper as? Mapper113
            ?: error("Expected Mapper113 for Mind Blower Pak; got ${nestlin.memory.mapper?.javaClass?.simpleName}")

        val prgSeen = linkedSetOf<Int>()
        val chrSeen = linkedSetOf<Int>()
        var frameCount = 0
        nestlin.addFrameListener(object : com.github.alondero.nestlin.ui.FrameListener {
            override fun frameUpdated(frame: com.github.alondero.nestlin.ppu.Frame) {
                val snap = mapper.snapshot()
                prgSeen.add(snap.banks["prgBank"] ?: -1)
                chrSeen.add(snap.banks["chrBank"] ?: -1)
                if (++frameCount >= frameNumber) nestlin.stop()
            }
        })
        nestlin.start()

        Assertions.assertTrue(
            prgSeen.size > 1 || prgSeen.firstOrNull()?.let { it != 0 } == true,
            "HES NTD-8 PRG bank never changed during boot " +
                "(prg seen: $prgSeen) — the \$4100+ chip-select gate may not be wired."
        )
        Assertions.assertTrue(
            chrSeen.size > 1 || chrSeen.firstOrNull()?.let { it != 0 } == true,
            "HES NTD-8 CHR bank never changed during boot " +
                "(chr seen: $chrSeen) — the \$4100+ chip-select gate may not be wired."
        )
    }

    @Test
    fun `mind blower pak chr banks match mesen2 at frame N`() {
        val rom = mindBlowerPakRom()
        assumeTrue(Files.exists(rom), "Mind Blower Pak ROM not found at $rom")
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")

        val reportsDir = Paths.get("build/reports/state-diffs/mind-blower-pak-frame-$frameNumber")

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
        println("Mind Blower Pak frame $frameNumber CHR banks: MATCH (8KB across the 8KB CHR window)")
    }
}
