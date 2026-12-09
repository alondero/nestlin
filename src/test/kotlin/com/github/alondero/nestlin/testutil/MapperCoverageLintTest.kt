package com.github.alondero.nestlin.testutil

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.name
import kotlin.io.path.readText

class MapperCoverageLintTest {

    private val gamepakDir: Path = Paths.get("src/main/kotlin/com/github/alondero/nestlin/gamepak")
    private val compareDir: Path = Paths.get("src/test/kotlin/com/github/alondero/nestlin/compare")
    private val gamePakSource: Path = gamepakDir.resolve("GamePak.kt")
    private val mapperSupport: Path = Paths.get("MAPPER_SUPPORT.md")

    @Test
    fun `every mapper is wired into GamePak dispatch and documented in MAPPER_SUPPORT`() {
        assertTrue(Files.isDirectory(gamepakDir), "expected to run from the project root; missing $gamepakDir")
        val gamePakText = gamePakSource.readText()
        val supportText = mapperSupport.readText()

        val documentedNumbers: Set<Int> = supportText.lineSequence()
            .filter { it.startsWith("## Mapper") }
            .map { it.substringBefore('(') }
            .flatMap { Regex("""\d+""").findAll(it).map { m -> m.value.toInt() } }
            .toSet()

        val problems = mutableListOf<String>()
        for (n in mapperNumbers()) {
            if (!Regex("""(?m)^\s*$n\s*->""").containsMatchIn(gamePakText)) {
                problems += "Mapper$n has no `$n -> Mapper$n(...)` dispatch arm in GamePak.createMapper()"
            }
            if (n !in documentedNumbers) {
                problems += "Mapper$n has no `## Mapper $n` section in MAPPER_SUPPORT.md"
            }
        }

        assertTrue(
            problems.isEmpty(),
            "New mapper bookkeeping is incomplete (see the new-mapper skill, Step 2/Step 4):\n  " +
                problems.joinToString("\n  "),
        )
    }

    @Test
    fun `every Mesen2 mapper regression test is in the mesen lane`() {
        assertTrue(Files.isDirectory(compareDir), "missing $compareDir")

        val regressionFiles = Files.list(compareDir).use { stream ->
            stream.filter { it.name.matches(Regex("""Mapper\d+.*RegressionTest\.kt""")) }
                .sorted()
                .toList()
        }
        assertTrue(
            regressionFiles.isNotEmpty(),
            "expected to find compare/Mapper*RegressionTest.kt files — has the package moved?",
        )

        val notInLane = regressionFiles.filter { file ->
            val text = file.readText()
            val subclassesBase = text.contains(": MapperRegressionTestBase")
            val requiresMesen2 = text.contains("@RequiresMesen2")
            val taggedMesen = Regex("""@(org\.junit\.jupiter\.api\.)?Tag\("mesen"\)""").containsMatchIn(text)
            !(subclassesBase || requiresMesen2 || taggedMesen)
        }.map { it.name }

        assertTrue(
            notInLane.isEmpty(),
            "These Mesen2 mapper regression tests are not in the 'mesen' lane, so " +
                "`./gradlew testMesenComparison` will not run them and `./gradlew test` may run them " +
                "against an absent oracle (the 24/26/64 bug). Subclass MapperRegressionTestBase, or " +
                "add @RequiresMesen2 / @Tag(\"mesen\"):\n  " + notInLane.joinToString("\n  "),
        )
    }

    private fun mapperNumbers(): List<Int> =
        Files.list(gamepakDir).use { stream ->
            stream.map { it.name }
                .map { Regex("""^Mapper(\d+)\.kt$""").find(it)?.groupValues?.get(1)?.toInt() }
                .filter { it != null }
                .map { it!! }
                .sorted()
                .toList()
        }
}
