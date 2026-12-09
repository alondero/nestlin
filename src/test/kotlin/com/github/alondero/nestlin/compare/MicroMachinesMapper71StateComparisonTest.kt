package com.github.alondero.nestlin.compare

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@org.junit.jupiter.api.Tag("mesen")
class MicroMachinesMapper71StateComparisonTest {

    @Test
    fun `Micro Machines render outputs match Mesen2 (mapper 71)`() {
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")
        val romPath: Path = locateRom() ?: run {
            assumeTrue(false
            , "Micro Machines (USA) ROM not found at S:/Media/Nintendo NES/Games — skipping.")
            return
        }

        val frameNumber = 120


        val nestlin = NestlinStateCapturer.captureState(romPath, frameNumber)
        val mesen2 = Mesen2StateCapturer.captureState(romPath, frameNumber)

        val chrDiff = firstDiff(nestlin.chr, mesen2.chr)
        val paletteDiff = firstDiff(nestlin.paletteRam, mesen2.paletteRam)
        val oamDiff = firstDiff(nestlin.oam, mesen2.oam)

        val nestlinPrgBank = nestlin.mapper?.banks?.get("prgBank") ?: -1
        val nestlinMirroringMode = nestlin.mapper?.registers?.get("firehawkMirrorUpper")

        val report = buildString {
            appendLine("Micro Machines (mapper 71) render-output compare at frame $frameNumber")
            appendLine("  PPU mask:    Nestlin=0x%02X  Mesen2=0x%02X"
                .format(nestlin.ppu.mask, mesen2.ppu.mask))
            appendLine("  PPU control: Nestlin=0x%02X  Mesen2=0x%02X (informational; phase-sensitive)"
                .format(nestlin.ppu.control, mesen2.ppu.control))
            appendLine("  Mapper prgBank (Nestlin snapshot): $nestlinPrgBank")
            appendLine("  Mapper firehawkMirrorUpper (Nestlin): $nestlinMirroringMode")
            appendLine("  CHR pattern: " + (chrDiff?.let { "MISMATCH at $it" } ?: "MATCH"))
            appendLine("  palette:     " + (paletteDiff?.let { "MISMATCH at $it" } ?: "MATCH"))
            appendLine("  OAM:         " + (oamDiff?.let { "MISMATCH at $it (informational; phase-sensitive)" } ?: "MATCH"))
        }
        println(report)

        Assertions.assertTrue(nestlin.chr.size == 0x2000 && mesen2.chr.size == 0x2000
        , "CHR pattern data not captured — cannot validate banking. " +
            "Mesen2 chr=${mesen2.chr.size} bytes, Nestlin chr=${nestlin.chr.size} bytes.")
        Assertions.assertNull(paletteDiff,
            "Palette RAM diverges from Mesen2 — wrong PRG bank executed (mapper 71 regression).\n$report"
        )
        Assertions.assertTrue(nestlinPrgBank in 0..15
        , "Nestlin prgBank=$nestlinPrgBank is out of valid 16-bank range.\n$report")
    }

    private fun firstDiff(a: IntArray, b: IntArray): String? {
        val len = minOf(a.size, b.size)
        for (i in 0 until len) {
            if (a[i] != b[i]) return "index %d: Nestlin=0x%02X Mesen2=0x%02X"
                .format(i, a[i], b[i])
        }
        if (a.size != b.size) return "length ${a.size} vs ${b.size}"
        return null
    }

    private fun locateRom(): Path? {
        System.getenv("NESTLIN_MICRO_MACHINES_ROM")?.let {
            val p = Paths.get(it); if (Files.exists(p)) return p
        }
        val libs = listOf("S:/Media/Nintendo NES/Games", "X:/src/nestlin/testroms")
        for (lib in libs) {
            val dir = Paths.get(lib)
            if (!Files.isDirectory(dir)) continue
            Files.list(dir).use { stream ->
                return stream.toList().firstOrNull {
                    val n = it.fileName.toString().lowercase()
                    n.endsWith(".nes") && n.contains("micro machines") && n.contains("usa")
                }
            }
        }
        return null
    }
}
