package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.testutil.TestRoms
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.startsWith
import org.junit.jupiter.api.Test
import java.nio.file.Paths

class Mesen2SessionResilienceTest {


    @Test
    fun `scriptBaseName is prefixed and derived from the rom filename`() {
        val name = Mesen2ProcessInstance.scriptBaseName(TestRoms.nestestPath())
        assertThat(name, equalTo("session_server_nestest_nes"))
    }

    @Test
    fun `scriptBaseName collapses every non-alphanumeric character to underscore`() {
        val name = Mesen2ProcessInstance.scriptBaseName(
            Paths.get("S:/Media/Nintendo NES/Games/Micro Machines (USA) (Unl).nes")
        )
        assertThat(name, startsWith("session_server_"))
        val suffix = name.removePrefix("session_server_")
        assertThat(suffix, equalTo("Micro_Machines__USA___Unl__nes"))
        check(suffix.all { it == '_' || it.isLetterOrDigit() }) {
            "sanitised basename still contains path-unsafe characters: $suffix"
        }
    }

    @Test
    fun `different roms get different script-data folders`() {
        val a = Mesen2ProcessInstance.scriptBaseName(Paths.get("roms/klax.nes"))
        val b = Mesen2ProcessInstance.scriptBaseName(Paths.get("roms/kirby.nes"))
        check(a != b) { "klax and kirby collapsed to the same folder: $a" }
    }


    @Test
    fun `Mesen2OamDumpRunner delegates path resolution to Mesen2Session`() {
        val key = "mesen2.path"
        val previous = System.getProperty(key)
        try {
            System.setProperty(key, "Z:/some/where/Mesen.exe")
            assertThat(
                Mesen2OamDumpRunner.mesen2Path(),
                equalTo(Mesen2Session.mesen2Path())
            )
        } finally {
            if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
        }
    }
}
