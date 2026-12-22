package com.github.alondero.nestlin.testutil

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.extension
import kotlin.io.path.readText

class TestAssertsLintTest {

    @Test
    fun `test names are ASCII so every locale can write their class files`() {
        val offenders = java.nio.file.Files.walk(java.nio.file.Paths.get("src")).use { paths ->
            paths.filter { it.toString().endsWith(".kt") }.toList().filter { file ->
                Regex("fun `[^`\\n]*[^\\x00-\\x7F`][^`\\n]*`").containsMatchIn(java.nio.file.Files.readString(file))
            }
        }
        org.junit.jupiter.api.Assertions.assertTrue(offenders.isEmpty(), "Non-ASCII function names in $offenders")
    }

    @Test
    fun `no new kotlin-test imports`() {
        val offenders = scan(KOTLIN_TEST_PATTERN, EXCLUDED)
        assertTrue(
            offenders.isEmpty(),
            "Do not import kotlin.test in this project — kotlin-test is not on " +
                "the classpath. Use testutil.assertThrowsWithMessage instead. " +
                "Offender(s): $offenders",
        )
    }

    @Test
    fun `no new Assertions_fail with non-lambda arg`() {
        val offenders = scan(ASSERTIONS_FAIL_PATTERN, EXCLUDED)
        val newOffenders = offenders.filter { it !in BASELINE_FAIL }
        assertTrue(
            newOffenders.isEmpty(),
            "JUnit 5's Assertions.fail(String) overload trips a Kotlin <V> " +
                "type-inference bug — use testutil.failTest(message) instead. " +
                "The lambda overload (Assertions.fail { \"...\" }) is fine. " +
                "New offender(s): $newOffenders",
        )

        val stale = BASELINE_FAIL.filter { it !in offenders }
        assertTrue(
            stale.isEmpty(),
            "Baselined files no longer match the Assertions.fail rule — remove " +
                "them from TestAssertsLintTest.BASELINE_FAIL so the list only " +
                "shrinks: $stale",
        )
    }

    @Test
    fun `Assertions_fail regex shape - lambdas pass, string args fail`() {
        val pattern = ASSERTIONS_FAIL_PATTERN[0]

        val allowed = listOf(
            """Assertions.fail { "msg" }""",
            """Assertions.fail({ "msg" })""",
            """Assertions.fail( { "msg" })""",
            """Assertions.fail(  { "msg" })""",
        )
        for (input in allowed) {
            assertTrue(
                !pattern.containsMatchIn(input),
                "Lambda-overload form should NOT trip ASSERTIONS_FAIL_PATTERN: $input",
            )
        }

        val banned = listOf(
            """Assertions.fail("msg")""",
            """Assertions.fail(failMessage)""",
            """Assertions.fail( "msg")""",
            """org.junit.jupiter.api.Assertions.fail("msg")""",
        )
        for (input in banned) {
            assertTrue(
                pattern.containsMatchIn(input),
                "Non-lambda string-arg form SHOULD trip ASSERTIONS_FAIL_PATTERN: $input",
            )
        }
    }

    private fun scan(patterns: List<Regex>, excluded: Set<String>): List<String> {
        val root = Paths.get("src/test/kotlin")
        assertTrue(Files.isDirectory(root), "expected to run from the project root; missing $root")
        return Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.extension == "kt" }.toList()
        }
            .map { it to relativePath(root, it) }
            .filter { (_, rel) -> rel !in excluded }
            .filter { (file, _) ->
                val source = stripComments(file.readText())
                patterns.any { it.containsMatchIn(source) }
            }
            .map { (_, rel) -> rel }
            .sorted()
    }

    private fun relativePath(root: Path, file: Path): String =
        root.relativize(file).toString().replace('\\', '/')

    private fun stripComments(source: String): String {
        val noBlock = BLOCK_COMMENT_RE.replace(source, "")
        return noBlock.lineSequence().joinToString("\n") { line ->
            val idx = line.indexOf("//")
            if (idx >= 0) line.substring(0, idx) else line
        }
    }

    companion object {

        private val BLOCK_COMMENT_RE = Regex("""/\*[\s\S]*?\*/""")

        private val KOTLIN_TEST_PATTERN = listOf(
            Regex("""import\s+kotlin\.test"""),
        )

        private val ASSERTIONS_FAIL_PATTERN = listOf(
            Regex("""Assertions\.fail\((?!\s*\{)"""),
            Regex("""import\s+org\.junit\.jupiter\.api\.Assertions\.fail(\b|$)"""),
        )

        private val EXCLUDED = setOf(
            "com/github/alondero/nestlin/testutil/TestAsserts.kt",
            "com/github/alondero/nestlin/testutil/TestAssertsTest.kt",
            "com/github/alondero/nestlin/testutil/TestAssertsLintTest.kt",
        )

        private val BASELINE_FAIL = setOf(
            "com/github/alondero/nestlin/SaveStateTest.kt",
            "com/github/alondero/nestlin/movie/MovieRoundTripTest.kt",
        )
    }
}
