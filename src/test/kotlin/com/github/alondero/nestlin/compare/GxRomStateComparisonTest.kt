package com.github.alondero.nestlin.compare

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@org.junit.jupiter.api.Tag("mesen")
class GxRomStateComparisonTest {

    companion object {
        private const val GAMES_DIR = "S:\\Media\\Nintendo NES\\Games"

        @JvmStatic
        fun data(): List<Arguments> = listOf(
            Arguments.of("Gumshoe", "$GAMES_DIR\\Gumshoe (USA, Europe).nes", 120),
            Arguments.of("Dragon Power", "$GAMES_DIR\\Dragon Power (USA).nes", 120),
            Arguments.of("Doraemon", "$GAMES_DIR\\Doraemon (Japan) (Rev A).nes", 120)
        )
    }

    @ParameterizedTest(name = "{0} @ frame {2}")
    @MethodSource("data")
    fun `render outputs match Mesen2`(label: String, romPathString: String, frameNumber: Int) {
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")
        val romPath: Path = Paths.get(romPathString)
        assumeTrue(Files.exists(romPath), "ROM not present: $romPath")

        val nestlin = NestlinStateCapturer.captureState(romPath, frameNumber)
        val mesen2 = Mesen2StateCapturer.captureState(romPath, frameNumber)

        val chrDiff = firstDiff(nestlin.chr, mesen2.chr)
        val paletteDiff = firstDiff(nestlin.paletteRam, mesen2.paletteRam)
        val oamDiff = firstDiff(nestlin.oam, mesen2.oam)

        val report = buildString {
            appendLine("$label (mapper 66) render-output compare at frame $frameNumber")
            appendLine("  PPU mask:    Nestlin=0x%02X  Mesen2=0x%02X".format(nestlin.ppu.mask, mesen2.ppu.mask))
            appendLine("  PPU control: Nestlin=0x%02X  Mesen2=0x%02X (informational; phase-sensitive)".format(nestlin.ppu.control, mesen2.ppu.control))
            appendLine("  CHR pattern: " + (chrDiff?.let { "MISMATCH at $it" } ?: "MATCH"))
            appendLine("  palette:     " + (paletteDiff?.let { "MISMATCH at $it" } ?: "MATCH"))
            appendLine("  OAM:         " + (oamDiff?.let { "MISMATCH at $it (informational; phase-sensitive)" } ?: "MATCH"))
        }
        println(report)

        Assertions.assertTrue(nestlin.chr.size == 0x2000 && mesen2.chr.size == 0x2000
        , "CHR pattern data not captured — cannot validate banking. Mesen2 chr=${mesen2.chr.size} bytes, Nestlin chr=${nestlin.chr.size} bytes.")
        Assertions.assertNull(chrDiff,
            "CHR pattern data diverges from Mesen2 — wrong CHR bank mapped (GxROM decode regression).\n$report"
        )
        Assertions.assertNull(paletteDiff,
            "Palette RAM diverges from Mesen2 — wrong PRG bank executed (GxROM decode regression).\n$report"
        )
    }

    private fun firstDiff(a: IntArray, b: IntArray): String? {
        val len = minOf(a.size, b.size)
        for (i in 0 until len) {
            if (a[i] != b[i]) return "index %d: Nestlin=0x%02X Mesen2=0x%02X".format(i, a[i], b[i])
        }
        if (a.size != b.size) return "length ${a.size} vs ${b.size}"
        return null
    }
}
