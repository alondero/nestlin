package com.github.alondero.nestlin.testutil

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Paths

class CommentScannerTest {

    @Test
    fun `c style scanner finds line and block comments`() {
        val comments = scan("Example.kt", "val a = 1 // one\n/* two */\nval b = 2")
        assertEquals(listOf("// one", "/* two */"), comments.map { it.text })
    }

    @Test
    fun `kotlin scanner supports nested block comments`() {
        val comments = scan("Example.kt", "/* outer /* inner */ still comment */ val a = 1")
        assertEquals(listOf("/* outer /* inner */ still comment */"), comments.map { it.text })
    }

    @Test
    fun `kotlin scanner ignores comment markers inside strings`() {
        val comments = scan("Example.kt", "val url = \"https://example.test\"\nval text = \"\"\"/* not a comment */\"\"\"")
        assertEquals(emptyList<String>(), comments.map { it.text })
    }

    @Test
    fun `kotlin scanner does not treat apostrophes in backtick identifiers as string starts`() {
        val source = """
            fun `stale-session completion does not corrupt the new session's state`() {
                // real comment
            }
        """.trimIndent()
        val comments = scan("ExampleTest.kt", source)
        assertEquals(listOf("// real comment"), comments.map { it.text })
    }

    @Test
    fun `python scanner ignores comment markers inside triple quoted strings`() {
        val comments = scan("example.py", "text = '''# not a comment'''\n# real comment\n")
        assertEquals(listOf("# real comment"), comments.map { it.text })
    }

    @Test
    fun `hash scanner ignores comment markers inside quoted strings`() {
        val comments = scan("example.sh", "echo \"# not a comment\"\n# real comment\n")
        assertEquals(listOf("# real comment"), comments.map { it.text })
    }

    @Test
    fun `hash scanner ignores heredoc content`() {
        val comments = scan("example.sh", "cat <<EOF\n# not a shell comment\nEOF\n# real comment\n")
        assertEquals(listOf("# real comment"), comments.map { it.text })
    }

    @Test
    fun `powershell scanner finds line and block comments`() {
        val comments = scan("example.ps1", "<# block #>\n# line\nWrite-Output ok")
        assertEquals(listOf("<# block #>", "# line"), comments.map { it.text })
    }

    @Test
    fun `powershell scanner understands backtick escaped quotes before hash text`() {
        val comments = scan(
            "example.ps1",
            "Write-Output \"`\"escaped`\" and # not a comment\"\n# real comment\n",
        )
        assertEquals(listOf("# real comment"), comments.map { it.text })
    }

    @Test
    fun `lua scanner finds line and block comments and ignores long strings`() {
        val comments = scan("example.lua", "-- line\n--[[ block ]]\nlocal s = [[-- not a comment]]")
        assertEquals(listOf("-- line", "--[[ block ]]"), comments.map { it.text })
    }

    @Test
    fun `batch scanner finds rem and double colon comments`() {
        val comments = scan("example.bat", "@echo off\r\nREM one\r\n@rem two\r\n:: three\r\necho ok\r\n")
        assertEquals(listOf("REM one", "@rem two", ":: three"), comments.map { it.text })
    }

    @Test
    fun `gitignore negation is not treated as a properties comment`() {
        val comments = scan(".gitignore", "*.nes\n!testroms/nestest.nes\n# real comment\n")
        assertEquals(listOf("# real comment"), comments.map { it.text })
    }

    @Test
    fun `xml scanner finds comments`() {
        val comments = scan("example.xml", "<root><!-- value --></root>")
        assertEquals(listOf("<!-- value -->"), comments.map { it.text })
    }

    @Test
    fun `cmake scanner finds comments in any position and ignores quoted hashes`() {
        val comments = scan("CMakeLists.txt", "project(x)# real comment\nset(x \"# not a comment\")\n")
        assertEquals(listOf("# real comment"), comments.map { it.text })
    }

    @Test
    fun `shebang is recognised as exempt`() {
        val text = "#!/usr/bin/env bash\necho ok\n"
        val comments = scan("example.sh", text)
        assertEquals(1, comments.size)
        assertTrue(CommentScanner.isExempt(text, comments.single()))
    }

    @Test
    fun `powershell requires directive is recognised as exempt`() {
        val text = "#requires -Version 5.0\nWrite-Output ok\n"
        val comments = scan("example.ps1", text)
        assertEquals(1, comments.size)
        assertTrue(CommentScanner.isExempt(text, comments.single()))
    }

    private fun scan(name: String, text: String) = CommentScanner.scan(Paths.get(name), text)
}
