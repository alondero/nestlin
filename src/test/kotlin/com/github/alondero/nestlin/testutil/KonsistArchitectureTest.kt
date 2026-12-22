package com.github.alondero.nestlin.testutil

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption

class KonsistArchitectureTest {

    @Test
    fun `no production code calls Enum values() - use Enum entries instead`() {
        productionFiles()
            .assertFalse(
                additionalMessage = "Use EnumClass.entries instead of EnumClass.values() " +
                    "(Kotlin 1.9+ EnumEntries, zero allocation). " +
                    "See SaveState.kt's readEnum helper.",
            ) { file ->
                stripComments(file.text).contains(".values()")
            }
    }

    @Test
    fun `Mapper classes reside in the gamepak package`() {
        productionFiles()
            .flatMap { it.classes() }
            .filter { it.name.matches(MAPPER_CLASS_NAME_RE) }
            .assertTrue(
                additionalMessage = "Mapper classes (Mapper0..Mapper228) must live in " +
                    "com.github.alondero.nestlin.gamepak — they are dispatched by " +
                    "GamePak.createMapper().",
            ) { it.resideInPackage("com.github.alondero.nestlin.gamepak..") }
    }

    @Test
    fun `internal subsystem packages do not cross-import each other`() {
        val leafPackages = LEAF_PACKAGES.map { "com.github.alondero.nestlin.$it" }.toSet()

        data class CrossImport(val fileId: String, val importedLeaves: Set<String>)

        val offenders: List<CrossImport> = productionFiles()
            .filter { file -> file.packagee?.fullyQualifiedName in leafPackages }
            .mapNotNull { file ->
                val pkg = file.packagee?.fullyQualifiedName ?: return@mapNotNull null
                val fileId = "${pkg.substringAfterLast('.')}/${file.nameWithExtension}"
                val origin = LEAF_PACKAGES.first { "com.github.alondero.nestlin.$it" == pkg }
                val importedLeaves = file.imports
                    .map { it.name }
                    .filter { it.startsWith("com.github.alondero.nestlin.") }
                    .mapNotNull { path ->
                        LEAF_PACKAGES.firstOrNull { other ->
                            other != origin && path.startsWith("com.github.alondero.nestlin.$other.")
                        }
                    }
                    .toSet()
                if (importedLeaves.isEmpty()) null else CrossImport(fileId, importedLeaves)
            }
            .toList()

        val newOffenders = offenders.filter { it.fileId !in LEAF_CROSS_IMPORT_BASELINE }

        org.junit.jupiter.api.Assertions.assertTrue(
            newOffenders.isEmpty(),
            "Internal subsystem packages (input, movie, rewind) must not cross-import " +
                "each other directly. cli/ is the CLI aggregator and is the documented " +
                "exception; everything else should collaborate via Nestlin, SaveState, " +
                "or a small shared interface in the parent package. " +
                "New offender(s): $newOffenders",
        )

        val stillOffending = offenders.map { it.fileId }.toSet()
        val stale = LEAF_CROSS_IMPORT_BASELINE - stillOffending
        org.junit.jupiter.api.Assertions.assertTrue(
            stale.isEmpty(),
            "Baseline entries no longer match the leaf-cross-import rule — remove them " +
                "from KonsistArchitectureTest.LEAF_CROSS_IMPORT_BASELINE so the list only " +
                "shrinks: $stale",
        )
    }

    @Test
    fun `emulated hardware is deterministic and silent`() {
        val offenders = productionFiles()
            .filter { file -> file.packagee?.fullyQualifiedName.orEmpty().removePrefix("com.github.alondero.nestlin.").substringBefore('.') in CORE_PACKAGES }
            .filter { file -> NONDETERMINISM_RE.containsMatchIn(stripComments(file.text)) }
            .map { it.nameWithExtension }
            .toSet()
        org.junit.jupiter.api.Assertions.assertEquals(
            CORE_PURITY_BASELINE,
            offenders,
            "cpu, ppu, apu and gamepak model hardware: RunLoop owns pacing and callers own output, so no " +
                "wall clock, sleeping, threads, unseeded randomness or printing. Fix new offenders; delete fixed baseline entries.",
        )
    }

    @Test
    fun `production scope excludes a nested worktree-style source tree`() {
        Files.createDirectories(PROBE_PARENT_DIR)
        val probeRoot = Files.createTempDirectory(PROBE_PARENT_DIR, "probe-")
        try {
            val probeDir = probeRoot
                .resolve("src").resolve("main").resolve("kotlin")
            val probeFile = probeDir.resolve(PROBE_FILE_NAME)

            Files.createDirectories(probeDir)
            Files.writeString(probeFile, PROBE_SOURCE, StandardOpenOption.CREATE_NEW)

            val probeFiles = Konsist
                .scopeFromDirectory(PROJECT_ROOT.relativize(probeDir).toString())
                .files

            org.junit.jupiter.api.Assertions.assertTrue(
                probeFiles.isNotEmpty(),
                "Konsist returned no files for the planted probe at $probeDir, so this " +
                    "test is not exercising what it claims to.",
            )

            org.junit.jupiter.api.Assertions.assertTrue(
                scopeToProductionRoot(probeFiles).isEmpty(),
                "scopeToProductionRoot() returned $probeFile from a nested " +
                    "worktree-style source tree — the root-only scope filter has been " +
                    "weakened or removed.",
            )

            org.junit.jupiter.api.Assertions.assertTrue(
                scopeToProductionRoot(Konsist.scopeFromProduction().files).isNotEmpty(),
                "scopeToProductionRoot() dropped every real production file — the filter " +
                    "is over-restrictive and these rules would pass vacuously.",
            )
        } finally {
            probeRoot.toFile().deleteRecursively()
        }
    }

    private fun productionFiles(): List<KoFileDeclaration> {
        val files = scopeToProductionRoot(Konsist.scopeFromProduction().files)

        org.junit.jupiter.api.Assertions.assertTrue(
            files.isNotEmpty(),
            "Production scope resolved to zero files under $PRODUCTION_SOURCE_ROOT — the " +
                "Konsist rules would pass vacuously. Check that Gradle's test working " +
                "directory is still the project root and that src/main/kotlin exists.",
        )

        return files
    }

    private fun scopeToProductionRoot(files: List<KoFileDeclaration>): List<KoFileDeclaration> =
        files.filter { it.residesUnder(PRODUCTION_SOURCE_ROOT) }

    private fun KoFileDeclaration.residesUnder(root: Path): Boolean =
        runCatching { Paths.get(path).toAbsolutePath().normalize().startsWith(root) }
            .getOrDefault(false)

    private fun stripComments(source: String): String {
        val noBlock = BLOCK_COMMENT_RE.replace(source, "")
        return noBlock.lineSequence().joinToString("\n") { line ->
            val idx = line.indexOf("//")
            if (idx >= 0) line.substring(0, idx) else line
        }
    }

    companion object {
        private val BLOCK_COMMENT_RE = Regex("""/\*[\s\S]*?\*/""")
        private val MAPPER_CLASS_NAME_RE = Regex("""^Mapper\d+$""")

        private val PROJECT_ROOT: Path = Paths.get("").toAbsolutePath().normalize()

        private val PRODUCTION_SOURCE_ROOT: Path =
            PROJECT_ROOT.resolve("src").resolve("main").resolve("kotlin").normalize()

        private const val PROBE_FILE_NAME = "KonsistScopeProbe.kt"
        private const val PROBE_PACKAGE = "com.github.alondero.nestlin.probe"

        private val PROBE_SOURCE: String = listOf(
            "package $PROBE_PACKAGE",
            "",
            "enum class ProbeReason { A, B }",
            "",
            "fun probeReasons(): Array<ProbeReason> = ProbeReason.values()",
        ).joinToString("\n")

        private val PROBE_PARENT_DIR: Path =
            PROJECT_ROOT.resolve("build").resolve("konsist-probe")

        private val CORE_PACKAGES = setOf("cpu", "ppu", "apu", "gamepak")
        private val CORE_PURITY_BASELINE = setOf("Cpu.kt", "Vrc6.kt")
        private val NONDETERMINISM_RE = Regex(
            """System\.(nanoTime|currentTimeMillis|out|err)|Thread[.(]|\bthread\(|\bprintln\(|Math\.random|Random\(\)|Random\.next|Instant\.now"""
        )

        private val LEAF_PACKAGES = listOf("input", "movie", "rewind")

        private val LEAF_CROSS_IMPORT_BASELINE = emptySet<String>()
    }
}
