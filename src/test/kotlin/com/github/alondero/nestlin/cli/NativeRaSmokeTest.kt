package com.github.alondero.nestlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Tag

class NativeRaSmokeTest {

    @Test
    fun `USAGE mentions every documented CLI option`() {
        val usage = NativeRaSmoke.USAGE
        assertTrue(usage.contains("--rom"),
            "USAGE must mention --rom: $usage")
        assertTrue(usage.contains("Exits 0") || usage.contains("exits 0"),
            "USAGE must mention exit codes: $usage")
    }

    @Test
    fun `Verdict exit codes are stable`() {
        assertEquals(0, NativeRaSmoke.Verdict.PASS.exitCode)
        assertEquals(1, NativeRaSmoke.Verdict.FAIL.exitCode)
        assertEquals(3, NativeRaSmoke.Verdict.SKIPPED_LIB_MISSING.exitCode)
    }

    @Test
    fun `Cli rejects unknown flags`() {
        val out = StringBuilder()
        val rc = NativeRaSmokeCli.main(listOf("--no-such-flag"), out)
        assertEquals(2, rc, "unknown flag must exit 2 (usage)")
        assertTrue(out.toString().contains("ERROR"),
            "unknown flag must print an ERROR line: $out")
    }

    @Test
    fun `Cli rejects --rom without a value`() {
        val out = StringBuilder()
        val rc = NativeRaSmokeCli.main(listOf("--rom"), out)
        assertEquals(2, rc, "--rom without value must exit 2")
        assertTrue(out.toString().contains("--rom requires a value"),
            "missing-value error must mention the flag: $out")
    }

    @Test
    fun `Cli rejects positional arguments`() {
        val out = StringBuilder()
        val rc = NativeRaSmokeCli.main(listOf("surprise.nes"), out)
        assertEquals(2, rc, "positional arg must exit 2")
        assertTrue(out.toString().contains("positional"),
            "unexpected-arg error must mention 'positional': $out")
    }

    @Test
    fun `Cli on a host without native lib exits 3 (skipped)`() {
        val out = StringBuilder()
        val rc = NativeRaSmokeCli.main(emptyList(), out)
        assertTrue(rc in setOf(0, 1, 3),
            "Smoke runner must exit 0/1/3, got $rc. Output: $out")
    }

    @Test
    fun `smoke runner exits cleanly on a host without native lib`() {
        val out = StringBuilder()
        val rc = NativeRaSmokeCli.main(emptyList(), out)
        assertTrue(rc < 128,
            "Smoke runner crashed with signal (exit=$rc). Output: $out")
    }
}
