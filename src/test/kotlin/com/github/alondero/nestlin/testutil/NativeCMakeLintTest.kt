package com.github.alondero.nestlin.testutil

import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Paths
import kotlin.io.path.readText

class NativeCMakeLintTest {

    @Test
    fun `cmake does not link libdl for windows or msys targets`() {
        val source = Paths.get("native/CMakeLists.txt").readText()
        val match = Regex(
            """(?m)^if\(([^)]*)\)\s*\r?\n\s*target_link_libraries\(rcheevos_facade PRIVATE dl pthread\)""",
        ).find(source)

        assertNotNull(match, "expected native/CMakeLists.txt to contain the POSIX dl/pthread link branch")
        val condition = match!!.groupValues[1]
        val excludesWindowsTargets = listOf("WIN32", "MSYS").all { marker ->
            Regex("""\bNOT\s+$marker\b""").containsMatchIn(condition)
        }
        assertTrue(
            excludesWindowsTargets,
            "the dl/pthread branch must exclude WIN32 and MSYS because those targets have no libdl; " +
                "condition was: $condition",
        )
    }
}
