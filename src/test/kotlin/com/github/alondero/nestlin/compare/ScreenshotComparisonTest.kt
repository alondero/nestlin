package com.github.alondero.nestlin.compare

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@RequiresMesen2
class ScreenshotComparisonTest {

    companion object {
        @JvmStatic
        fun data(): List<Arguments> = listOf(
            Arguments.of("tetris.nes", 60, 0.0),
            Arguments.of("lolo1.nes", 60, 0.0),
            Arguments.of("kirby.nes", 150, 20.0)
        )
    }

    private fun resolveRom(romName: String): Path {
        val root = System.getenv("NESTLIN_TESTROMS")?.let(Paths::get) ?: Paths.get("testroms")
        val rom = root.resolve(romName).toAbsolutePath()
        assumeTrue(Files.exists(rom), "ROM not found at $rom (set NESTLIN_TESTROMS to the ROM directory)")
        return rom
    }

    @ParameterizedTest(name = "{0} @ frame {1}")
    @MethodSource("data")
    fun compareFrames(romName: String, frameNumber: Int, threshold: Double) {
        val romPath = resolveRom(romName)
        val reportsDir = Paths.get("build/reports/screenshot-diffs/$romName-frame-$frameNumber")
        val nestlinPng = reportsDir.resolve("nestlin.png")
        val mesen2Png = reportsDir.resolve("mesen2.png")
        val diffPng = reportsDir.resolve("diff.png")

        NestlinHeadlessRunner.captureFrame(romPath, frameNumber, nestlinPng)

        Mesen2ReferenceRunner.captureFrame(romPath, frameNumber, mesen2Png)

        val result = diff(nestlinPng, mesen2Png, threshold)

        println("$romName frame $frameNumber: ${result.matchPercentage}% match (${result.mismatchedPixels}/${result.totalPixels} pixels differ)")

        if (!result.match) {
            writeDiffImage(nestlinPng, mesen2Png, diffPng)
            val failMessage = "Frame mismatch for $romName at frame $frameNumber: " +
                "${result.mismatchedPixels}/${result.totalPixels} pixels differ " +
                "(${result.matchPercentage}% match, threshold requires ${100.0 - threshold}%). " +
                "First mismatch at ${result.firstMismatch}. " +
                "See diff at: $diffPng"
            throw org.opentest4j.AssertionFailedError(failMessage)
        }
    }
}
