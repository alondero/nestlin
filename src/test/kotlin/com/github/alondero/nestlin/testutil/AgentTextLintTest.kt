package com.github.alondero.nestlin.testutil

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.readBytes
import kotlin.io.path.readText

/**
 * Lint-as-test for text that is injected into coding-agent sessions.
 *
 * Always-loaded instructions have a real context cost, and duplicated copies
 * drift. AGENTS.md is therefore the canonical root; CLAUDE.md is only a
 * compatibility pointer. Skill bodies are loaded on demand, but their
 * front-matter descriptions are discovery text and stay concise.
 */
class AgentTextLintTest {

    @Test
    fun `root agent instructions are single-sourced and small`() {
        val agents = Paths.get("AGENTS.md")
        val claude = Paths.get("CLAUDE.md")
        assertTrue(Files.isRegularFile(agents), "AGENTS.md must exist")
        assertTrue(Files.isRegularFile(claude), "CLAUDE.md must exist")
        assertTrue(
            !Files.readAttributes(agents, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).isSymbolicLink,
            "AGENTS.md is canonical content now; do not turn it back into a symlink",
        )
        assertTrue(
            !Files.exists(Paths.get(".claude/agents.md")),
            "Do not restore .claude/agents.md; it was a second diverging copy of AGENTS.md",
        )

        val agentsBytes = agents.readBytes().size
        val claudeBytes = claude.readBytes().size
        val claudeText = claude.readText()
        assertTrue(claudeBytes <= 512, "CLAUDE.md is only a pointer (${claudeBytes} bytes, budget 512)")
        assertTrue(claudeText.contains("AGENTS.md"), "CLAUDE.md must point at AGENTS.md")
        assertTrue(
            agentsBytes + claudeBytes <= 4096,
            "Always-loaded root instructions cost context on every session: " +
                "${agentsBytes + claudeBytes} bytes exceed the 4096-byte budget",
        )
    }

    @Test
    fun `skill discovery descriptions stay concise`() {
        val skillsRoot = Paths.get(".claude/skills")
        assertTrue(Files.isDirectory(skillsRoot), "expected skills directory $skillsRoot")
        val failures = Files.list(skillsRoot).use { stream ->
            stream.filter { Files.isDirectory(it) }
                .toList()
                .map { it.resolve("SKILL.md") }
                .filter { Files.isRegularFile(it) }
                .mapNotNull { skill ->
                    val match = Regex("""^description:\s*(.*)$""", RegexOption.MULTILINE)
                        .find(skill.readText())
                    when {
                        match == null -> "${skill.parent.fileName}: missing front-matter description"
                        match.groupValues[1].length > MAX_SKILL_DESCRIPTION_CHARS ->
                            "${skill.parent.fileName}: ${match.groupValues[1].length} chars exceeds " +
                                "$MAX_SKILL_DESCRIPTION_CHARS"
                        else -> null
                    }
                }
        }
        assertTrue(
            failures.isEmpty(),
            "Skill descriptions are discovery text shown to agents; keep them concise. $failures",
        )
    }

    @Test
    fun `agent-facing text does not hard-code one machine layout`() {
        val files = mutableListOf(Paths.get("AGENTS.md"), Paths.get("CLAUDE.md"))
        Files.walk(Paths.get(".claude/skills")).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".md") }
                .forEach { files.add(it) }
        }
        val offenders = files.mapNotNull { file ->
            val line = file.readText().lines().firstOrNull { MACHINE_LOCAL_PATH.containsMatchIn(it) }
            line?.let { "$file: $it" }
        }
        assertTrue(
            offenders.isEmpty(),
            "Machine-specific paths belong in ignored CLAUDE.local.md or environment variables, " +
                "not tracked agent context. Offender(s): $offenders",
        )
    }

    @Test
    fun `machine-local path matcher catches Windows backslash paths`() {
        assertTrue(
            MACHINE_LOCAL_PATH.containsMatchIn("""X:\src\nestlin\tools\Mesen2\Mesen.exe"""),
            "The lint must catch the Windows backslash paths it is meant to keep out",
        )
    }

    companion object {
        private const val MAX_SKILL_DESCRIPTION_CHARS = 240

        private val MACHINE_LOCAL_PATH = Regex(
            """(?:[A-Za-z]:[\\/](?:src|Users|Media)(?:[\\/]|\b)|/home/alond(?:/|\b)|/mnt/[a-z]/)"""
        )
    }
}
