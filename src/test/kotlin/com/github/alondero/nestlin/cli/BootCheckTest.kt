package com.github.alondero.nestlin.cli

import com.github.alondero.nestlin.testutil.TestRoms
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

class BootCheckTest {


    @Test
    fun `FAIL when never rendered and screen is blank`() {
        val (grade, reasons) = BootCheck.gradeSignals(
            renderingEnabledByFrame = null, maxNonBlankRatio = 0.0,
            distinctPrgStates = 1, distinctChrStates = 1, distinctFramePCs = 5,
        )
        assertEquals(BootCheck.Grade.FAIL, grade)
        assertTrue(reasons.single().contains("did not boot to a picture"))
    }

    @Test
    fun `PASS when rendered, drawn, banks moved, PC advancing`() {
        val (grade, reasons) = BootCheck.gradeSignals(
            renderingEnabledByFrame = 8, maxNonBlankRatio = 0.42,
            distinctPrgStates = 3, distinctChrStates = 4, distinctFramePCs = 40,
        )
        assertEquals(BootCheck.Grade.PASS, grade)
        assertTrue(reasons.isEmpty())
    }

    @Test
    fun `WARN when rendering on but screen near-empty (CHR-bank smell)`() {
        val (grade, reasons) = BootCheck.gradeSignals(
            renderingEnabledByFrame = 10, maxNonBlankRatio = 0.005,
            distinctPrgStates = 2, distinctChrStates = 2, distinctFramePCs = 30,
        )
        assertEquals(BootCheck.Grade.WARN, grade)
        assertTrue(reasons.any { it.contains("almost empty") })
    }

    @Test
    fun `WARN (not FAIL) when blank but rendering WAS enabled`() {
        val (grade, _) = BootCheck.gradeSignals(
            renderingEnabledByFrame = 3, maxNonBlankRatio = 0.0,
            distinctPrgStates = 2, distinctChrStates = 1, distinctFramePCs = 20,
        )
        assertEquals(BootCheck.Grade.WARN, grade)
    }

    @Test
    fun `WARN notes a wedged PC`() {
        val (grade, reasons) = BootCheck.gradeSignals(
            renderingEnabledByFrame = 5, maxNonBlankRatio = 0.3,
            distinctPrgStates = 2, distinctChrStates = 2, distinctFramePCs = 1,
        )
        assertEquals(BootCheck.Grade.WARN, grade)
        assertTrue(reasons.any { it.contains("wedged") })
    }


    @Test
    fun `usage error when no rom given`() {
        val out = StringBuilder()
        assertEquals(BootCheck.EXIT_USAGE, BootCheckCli.main(emptyList(), out))
        assertTrue(out.contains("usage:"))
    }

    @Test
    fun `usage error on non-integer frames`() {
        val out = StringBuilder()
        assertEquals(BootCheck.EXIT_USAGE, BootCheckCli.main(listOf("x.nes", "--frames", "lots"), out))
    }


    @Test
    fun `boots nestest end-to-end and reports a verdict`() {
        val rom = TestRoms.nestestPath()
        assumeTrue(Files.exists(rom), "nestest.nes not found at $rom")

        val out = StringBuilder()
        val verdict = BootCheck.run(BootCheck.Options(rom, frames = 30), out)

        assertTrue(verdict.loaded, "expected a mapper to load for nestest")
        assertFalse(verdict.threw, "nestest should not throw: ${verdict.threwMessage}")
        assertEquals("Mapper0", verdict.mapperName)
        assertEquals(30, verdict.framesRun)
        assertTrue(out.contains("BOOTCHECK VERDICT:"), "report must contain the greppable verdict line")
    }
}
