package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ui.FrameListener
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Assertions.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class GimmickPalBootTest {

    private data class BootResult(
        val ppuMask: Int,
        val distinctColors: Int,
        val instructions: Int,
        val maxMaskSeen: Int,
        val firstRenderFrame: Int
    )

    @Test
    fun `Gimmick Europe boots under PAL timing`() {
        val rom = locateRom()
        assumeTrue(rom != null, "Mr. Gimmick (Europe) ROM not found — set NESTLIN_GIMMICK_ROM or place it in the NO-INTRO library. Skipping PAL boot validation.")

        val pal = run(rom!!, Region.PAL, frames = 900)
        println("[GimmickPalBoot] PAL  -> $pal")

        assertTrue(pal.maxMaskSeen and 0x18 != 0, "PAL: rendering never enabled (PPUMASK=${pal.ppuMask}, maxSeen=${pal.maxMaskSeen}) — still stuck at boot")
        assertTrue(pal.distinctColors > 4, "PAL: frame is essentially blank (${pal.distinctColors} colours) — game did not boot")
    }

    private fun run(rom: Path, region: Region, frames: Int): BootResult {
        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            config.regionOverride = region
        }
        var frameCount = 0
        var last: Frame? = null
        var maxMask = 0
        var firstRenderFrame = -1
        nestlin.addFrameListener(object : FrameListener {
            override fun frameUpdated(frame: Frame) {
                frameCount++; last = frame
                val m = nestlin.ppuMask()
                if (m > maxMask) maxMask = m
                if (firstRenderFrame < 0 && (m and 0x18) != 0) firstRenderFrame = frameCount
            }
        })
        nestlin.load(rom)
        nestlin.powerReset()

        var guard = frames.toLong() * 40_000
        while (frameCount < frames && guard-- > 0) nestlin.stepCpuCycle()

        val colors = last?.let { f -> f.scanlines.flatMap { it.asList() }.toHashSet().size } ?: 0
        return BootResult(nestlin.ppuMask(), colors, nestlin.cpu.getInstructionCount(), maxMask, firstRenderFrame)
    }

    private fun locateRom(): Path? {
        val candidates = listOfNotNull(
            System.getenv("NESTLIN_GIMMICK_ROM"),
            "S:/Media/Nintendo NES/Games/Mr. Gimmick (Europe).nes",
            "S:/Media/Nintendo NES/Games/Gimmick! (Europe).nes",
            "X:/src/nestlin/testroms/Mr. Gimmick (Europe).nes"
        )
        return candidates.map { Paths.get(it) }.firstOrNull { Files.exists(it) }
    }
}
