package com.github.alondero.nestlin.testutil

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class TaskGraphLintTest {

    @Test
    fun `jar depends on writeNativeRaManifest so clean builds succeed`() {
        assertHasDependency("jar", "writeNativeRaManifest", REQUIRED_REASON)
    }

    @Test
    fun `jar depends on copyNativeRa so the plain JAR ships the native library`() {
        assertHasDependency("jar", "copyNativeRa", REQUIRED_REASON)
    }

    @Test
    fun `test depends on writeNativeRaManifest so clean builds succeed`() {
        assertHasDependency("test", "writeNativeRaManifest", REQUIRED_REASON)
    }

    @Test
    fun `test depends on copyNativeRa so the test classpath sees the native library`() {
        assertHasDependency("test", "copyNativeRa", REQUIRED_REASON)
    }

    @Test
    fun `testPerformance depends on writeNativeRaManifest so its isolated classpath is complete`() {
        assertHasDependency("testPerformance", "writeNativeRaManifest", REQUIRED_REASON)
    }

    @Test
    fun `testPerformance depends on copyNativeRa so its isolated classpath is complete`() {
        assertHasDependency("testPerformance", "copyNativeRa", REQUIRED_REASON)
    }

    @Test
    fun `shadowJar depends on writeNativeRaManifest so the fat JAR ships MANIFEST dot json`() {
        assertHasDependency("shadowJar", "writeNativeRaManifest", REQUIRED_REASON)
    }

    @Test
    fun `shadowJar depends on copyNativeRa so the fat JAR ships the native library`() {
        assertHasDependency("shadowJar", "copyNativeRa", REQUIRED_REASON)
    }

    @Test
    fun `javaexec verification tasks depend on the native resource chain`() {
        for (consumer in listOf("diverge", "opcodeBench", "coreBench", "romBench", "romVerify", "raBench", "bootcheck")) {
            assertHasDependency(consumer, "writeNativeRaManifest", REQUIRED_REASON)
            assertHasDependency(consumer, "copyNativeRa", REQUIRED_REASON)
        }
    }

    private fun assertHasDependency(consumer: String, provider: String, reason: String) {
        val source = buildScriptSource()
        val consumerBlocks = consumerBlocks(source, consumer)
        assertTrue(
            consumerBlocks.isNotEmpty(),
            "Could not find a `tasks.named` or `tasks.register` block for `:$consumer` in build.gradle.kts. " +
                "Has the task been renamed? $reason",
        )
        val providesEdge = consumerBlocks.any { block -> providesEdgeIn(block, provider) }
        assertTrue(
            providesEdge,
            "build.gradle.kts must declare an explicit `dependsOn($provider)` " +
                "inside the `tasks.named` or `tasks.register` block for `:$consumer`. " +
                "Without it, Gradle 8.5's implicit-dependency validator fails " +
                "`./gradlew build` / `./gradlew shadowJar`. $reason",
        )
    }

    private fun providesEdgeIn(block: String, provider: String): Boolean {
        val regex = Regex("""(?m)\bdependsOn\s*\(""")
        for (match in regex.findAll(block)) {
            val open = match.range.last
            var depth = 1
            var i = open + 1
            while (i < block.length && depth > 0) {
                val c = block[i]
                if (c == '"') {
                    val end = block.indexOf('"', i + 1)
                    if (end < 0) return false
                    i = end + 1
                    continue
                }
                if (c == '$' && i + 1 < block.length && block[i + 1] == '{') {
                    var d = 1
                    var j = i + 2
                    while (j < block.length && d > 0) {
                        when (block[j]) {
                            '{' -> d++
                            '}' -> d--
                        }
                        j++
                    }
                    i = j
                    continue
                }
                when (c) {
                    '(' -> depth++
                    ')' -> depth--
                }
                if (depth == 0) break
                i++
            }
            if (depth != 0) continue
            val args = block.substring(open + 1, i)
            if (Regex("""\b${Regex.escape(provider)}\b""").containsMatchIn(args)) {
                return true
            }
        }
        return false
    }

    private fun buildScriptSource(): String {
        val root: Path = Paths.get("build.gradle.kts")
        assertTrue(Files.isRegularFile(root), "expected to run from the project root; missing $root")
        val raw = root.toFile().readText(Charsets.UTF_8)
        val noBlock = BLOCK_COMMENT_RE.replace(raw, "")
        val sb = StringBuilder(noBlock.length)
        var i = 0
        while (i < noBlock.length) {
            val c = noBlock[i]
            if (c == '"' && i + 2 < noBlock.length && noBlock[i + 1] == '"' && noBlock[i + 2] == '"') {
                val end = noBlock.indexOf("\"\"\"", i + 3)
                val stop = if (end < 0) noBlock.length else end + 3
                sb.append(noBlock, i, stop)
                i = stop
                continue
            }
            if (c == '"') {
                sb.append('"')
                var j = i + 1
                while (j < noBlock.length && noBlock[j] != '"') {
                    if (noBlock[j] == '\\' && j + 1 < noBlock.length) {
                        sb.append(noBlock, j, j + 2)
                        j += 2
                    } else {
                        sb.append(noBlock[j])
                        j++
                    }
                }
                if (j < noBlock.length) {
                    sb.append('"')
                    j++
                }
                i = j
                continue
            }
            if (c == '/' && i + 1 < noBlock.length && noBlock[i + 1] == '*') {
                val end = noBlock.indexOf("*/", i + 2)
                i = if (end < 0) noBlock.length else end + 2
                continue
            }
            if (c == '/' && i + 1 < noBlock.length && noBlock[i + 1] == '/') {
                val nl = noBlock.indexOf('\n', i)
                val stop = if (nl < 0) noBlock.length else nl
                i = stop
                continue
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private fun consumerBlocks(source: String, consumer: String): List<String> {
        val regex = Regex(
            """tasks\.(?:named|register)\s*(?:<[^>]*>)?\s*\(\s*"${Regex.escape(consumer)}"\s*\)\s*\{"""
        )
        val out = mutableListOf<String>()
        for (match in regex.findAll(source)) {
            val openBrace = match.range.last
            var depth = 1
            var i = openBrace + 1
            while (i < source.length && depth > 0) {
                val c = source[i]
                if (c == '"') {
                    val end = source.indexOf('"', i + 1)
                    if (end < 0) break
                    i = end + 1
                    continue
                }
                if (c == '$' && i + 1 < source.length && source[i + 1] == '{') {
                    var d = 1
                    var j = i + 2
                    while (j < source.length && d > 0) {
                        when (source[j]) {
                            '{' -> d++
                            '}' -> d--
                        }
                        j++
                    }
                    i = j
                    continue
                }
                when (c) {
                    '{' -> depth++
                    '}' -> depth--
                }
                i++
            }
            if (depth == 0) {
                out += source.substring(match.range.first, i)
            }
        }
        return out
    }

    companion object {
        private val BLOCK_COMMENT_RE = Regex("""/\*[\s\S]*?\*/""")

        private const val REQUIRED_REASON: String =
            "See issue #312 (ci(build): add task-graph and shadowJar dependency validation). " +
                "The original regressions are PRs #303 (triangle DAC) and #307 (OAM DMA)."
    }
}
