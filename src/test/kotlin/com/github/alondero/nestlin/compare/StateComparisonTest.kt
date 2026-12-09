package com.github.alondero.nestlin.compare

import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Files
import java.nio.file.Paths

@Disabled("Cross-emulator full state is captured at different points in the frame")
@org.junit.jupiter.api.Tag("mesen")
class StateComparisonTest {

    companion object {
        @JvmStatic
        fun data(): List<Arguments> = listOf(
            Arguments.of("tetris.nes", 60),
            Arguments.of("lolo1.nes", 60),
            Arguments.of("kirby.nes", 150)
        )
    }

    @ParameterizedTest(name = "{0} @ frame {1}")
    @MethodSource("data")
    fun compareStates(romName: String, frameNumber: Int) {
        assumeTrue(Mesen2StateCapturer.isMesen2Available(), "Mesen2 not available")

        val romPath = Paths.get("testroms/$romName")
        val reportsDir = Paths.get("build/reports/state-diffs/$romName-frame-$frameNumber")

        val nestlinState = NestlinStateCapturer.captureState(romPath, frameNumber)
        val mesen2State = Mesen2StateCapturer.captureState(romPath, frameNumber)

        val nestlinJsonPath = reportsDir.resolve("nestlin-state.json")
        val mesen2JsonPath = reportsDir.resolve("mesen2-state.json")

        Files.createDirectories(nestlinJsonPath.parent)
        Files.writeString(nestlinJsonPath, nestlinState.toJson())
        Files.writeString(mesen2JsonPath, mesen2State.toJson())

        val diff = StateComparator.compare(nestlinState, mesen2State)

        println("$romName frame $frameNumber: ${if (diff.match) "MATCH" else "MISMATCH"}")
        if (!diff.match) {
            println(diff.message)
        }

        val diffReportPath = reportsDir.resolve("diff-report.txt")
        StateComparator.writeReport(diff, nestlinState, mesen2State, diffReportPath)

        if (!diff.match) {
            val failMessage: String = diff.message + "\nSee: $diffReportPath"
            throw org.opentest4j.AssertionFailedError(failMessage)
        }
    }
}
