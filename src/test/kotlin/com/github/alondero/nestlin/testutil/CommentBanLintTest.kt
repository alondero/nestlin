package com.github.alondero.nestlin.testutil

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

class CommentBanLintTest {

    @Test
    fun `repository source files contain no comments beyond the ratchet baseline`() {
        val root = Paths.get("")
        assertTrue(Files.isDirectory(root.resolve("src")), "expected to run from the project root")

        val offenders = Files.walk(root).use { stream ->
            stream.filter { it.isRegularFile() }
                .filter { isInScope(root, it) }
                .toList()
        }
            .associate { file ->
                val text = file.readText()
                val relative = root.relativize(file).toString().replace('\\', '/')
                relative to CommentScanner.scan(file, text).count { !CommentScanner.isExempt(text, it) }
            }
            .filterValues { it > 0 }

        val result = evaluateRatchet(offenders, BASELINE)
        assertTrue(
            result.failures.isEmpty(),
            "Comments are banned in source, script, native, build, and workflow files. " +
                "Move durable rationale into docs/adr or the appropriate guide, and track incomplete work in an issue. " +
                result.failures.joinToString("\n"),
        )
    }

    @Test
    fun `ratchet rejects comments in a previously clean file`() {
        val result = evaluateRatchet(mapOf("src/New.kt" to 1), emptyMap())
        assertEquals(listOf("new comments in src/New.kt: 1"), result.failures)
    }

    @Test
    fun `ratchet rejects growth in a baselined file`() {
        val result = evaluateRatchet(mapOf("native/example.c" to 3), mapOf("native/example.c" to 2))
        assertEquals(listOf("comment count grew in native/example.c: 3 > baseline 2"), result.failures)
    }

    @Test
    fun `ratchet requires reduced baselines to be updated`() {
        val result = evaluateRatchet(mapOf("native/example.c" to 1), mapOf("native/example.c" to 2))
        assertEquals(listOf("comment count shrank in native/example.c: update baseline from 2 to 1"), result.failures)
    }

    @Test
    fun `ratchet requires deleted or cleaned baselines to be removed`() {
        val result = evaluateRatchet(emptyMap(), mapOf("native/example.c" to 2))
        assertEquals(listOf("stale comment baseline for native/example.c"), result.failures)
    }

    @Test
    fun `ratchet accepts an exact baseline`() {
        val result = evaluateRatchet(mapOf("native/example.c" to 2), mapOf("native/example.c" to 2))
        assertTrue(result.failures.isEmpty())
    }

    private fun isInScope(root: Path, file: Path): Boolean {
        val relative = root.relativize(file).toString().replace('\\', '/')
        val parts = relative.split('/')
        if (parts.any { it == ".git" || it == ".gradle" || it == "build" || it == ".devin" }) return false
        if (relative.startsWith(".claude/worktrees/")) return false
        return CommentScanner.isScannable(file)
    }

    private fun evaluateRatchet(actual: Map<String, Int>, baseline: Map<String, Int>): RatchetResult {
        val failures = mutableListOf<String>()
        for ((file, count) in actual.toSortedMap()) {
            val allowed = baseline[file]
            when {
                allowed == null -> failures += "new comments in $file: $count"
                count > allowed -> failures += "comment count grew in $file: $count > baseline $allowed"
                count < allowed -> failures += "comment count shrank in $file: update baseline from $allowed to $count"
            }
        }
        for (file in baseline.keys - actual.keys) {
            failures += "stale comment baseline for $file"
        }
        return RatchetResult(failures)
    }

    private data class RatchetResult(val failures: List<String>)

    companion object {
        private val BASELINE = emptyMap<String, Int>()
    }
}
