package com.github.alondero.nestlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("nativeRa")
class NativeRaSmokeRunTest {

    @Test
    fun `every nra-smoke step passes against the native library`() {
        val out = StringBuilder()

        val verdict = NativeRaSmoke.run(out)

        assertEquals(NativeRaSmoke.Verdict.PASS, verdict, "nra-smoke did not pass:\n$out")
        assertFalse(out.contains(" FAIL "), "a smoke step reported FAIL:\n$out")
    }
}
