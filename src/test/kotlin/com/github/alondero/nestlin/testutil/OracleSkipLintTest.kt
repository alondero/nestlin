package com.github.alondero.nestlin.testutil

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.extension
import kotlin.io.path.readText

/**
 * Lint-as-test: new Mesen2 oracle tests must use the loud `@RequiresMesen2`
 * extension rather than a bare `assumeTrue` that silently turns a missing
 * oracle into a green run. Existing offenders are grandfathered and the
 * baseline may only shrink.
 */
class OracleSkipLintTest {

    @Test
    fun `no new bare Mesen2 availability assumptions`() {
        val root = Paths.get("src/test/kotlin/com/github/alondero/nestlin/compare")
        assertTrue(Files.isDirectory(root), "expected comparison-test directory $root")
        val offenders = Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.extension == "kt" }.toList()
        }
            .filter { BARE_MESEN_ASSUME.containsMatchIn(it.readText()) }
            .map { root.relativize(it).toString().replace('\\', '/') }
            .sorted()

        val newOffenders = offenders.filter { it !in BASELINE }
        assertTrue(
            newOffenders.isEmpty(),
            "Use @RequiresMesen2 for oracle-dependent tests; bare assumeTrue can silently skip. " +
                "New offender(s): $newOffenders",
        )
        val stale = BASELINE.filter { it !in offenders }
        assertTrue(
            stale.isEmpty(),
            "Baselined files no longer use bare Mesen2 assumeTrue; remove them so the baseline only shrinks: $stale",
        )
    }

    companion object {
        private val BARE_MESEN_ASSUME = Regex(
            """assumeTrue\s*\([^\n]*(?:Mesen2|isMesen2Available)"""
        )

        /** Snapshot 2026-12-06. This list must only shrink. */
        private val BASELINE = setOf(
            "AkiraMesen2OracleTest.kt",
            "GxRomStateComparisonTest.kt",
            "Mapper113RegressionTest.kt",
            "Mapper33RegressionTest.kt",
            "Mapper64KlaxRegressionTest.kt",
            "Mesen2Session.kt",
            "Mesen2StateCapturerSmokeTest.kt",
            "MicroMachinesDivergenceSweepTest.kt",
            "MicroMachinesMapper71StateComparisonTest.kt",
            "StateCaptureIntegrationTest.kt",
            "StateComparisonTest.kt",
        )
    }
}
