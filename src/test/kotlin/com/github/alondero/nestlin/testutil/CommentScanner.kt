package com.github.alondero.nestlin.testutil

import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.name

data class SourceComment(val start: Int, val end: Int, val kind: Kind, val text: String) {
    enum class Kind { LINE, BLOCK }
}

object CommentScanner {
    fun scan(path: Path, text: String): List<SourceComment> {
        val extension = path.extension.lowercase()
        val name = path.name.lowercase()
        return when {
            extension in setOf("kt", "kts") || extension == "gradle" -> scanCStyle(text, nested = true, rawStrings = true)
            extension in setOf("c", "h", "java") -> scanCStyle(text, nested = false, rawStrings = false)
            extension == "py" -> scanPython(text)
            extension == "sh" || name in setOf("gradlew", "commit-msg", "pre-commit") -> scanHash(text)
            extension in setOf("ps1", "psm1") -> scanPowerShell(text)
            extension in setOf("yml", "yaml") -> scanHash(text)
            name == "cmakelists.txt" -> scanHash(text, hashAnywhere = true)
            extension == "properties" -> scanHash(text, properties = true)
            name in setOf(".gitignore", ".gitattributes") -> scanHash(text)
            extension == "lua" -> scanLua(text)
            extension in setOf("bat", "cmd") -> scanBatch(text)
            extension in setOf("xml", "html", "htm", "svg") -> scanXml(text)
            else -> emptyList()
        }
    }

    fun isScannable(path: Path): Boolean {
        val extension = path.extension.lowercase()
        val name = path.name.lowercase()
        return extension in setOf(
            "kt", "kts", "java", "c", "h", "py", "sh", "ps1", "psm1", "yml", "yaml",
            "properties", "lua", "bat", "cmd", "gradle", "xml", "html", "htm", "svg",
        ) || name in setOf(".gitignore", ".gitattributes", "gradlew", "commit-msg", "pre-commit", "cmakelists.txt")
    }

    fun isExempt(text: String, comment: SourceComment): Boolean =
        (comment.start == 0 && text.startsWith("#!")) || comment.text.startsWith("#requires ")

    private fun scanCStyle(text: String, nested: Boolean, rawStrings: Boolean): List<SourceComment> {
        val comments = mutableListOf<SourceComment>()
        var i = 0
        var state = State.CODE
        var quote = ' '
        while (i < text.length) {
            val c = text[i]
            when (state) {
                State.CODE -> when {
                    text.startsWith("//", i) -> {
                        val end = lineEnd(text, i + 2)
                        comments += SourceComment(i, end, SourceComment.Kind.LINE, text.substring(i, end))
                        i = end
                    }
                    text.startsWith("/*", i) -> {
                        var depth = 1
                        var end = i + 2
                        while (end < text.length && depth > 0) {
                            if (nested && text.startsWith("/*", end)) {
                                depth++
                                end += 2
                            } else if (text.startsWith("*/", end)) {
                                depth--
                                end += 2
                            } else {
                                end++
                            }
                        }
                        comments += SourceComment(i, end, SourceComment.Kind.BLOCK, text.substring(i, end))
                        i = end
                    }
                    rawStrings && text.startsWith(TRIPLE_QUOTE, i) -> {
                        state = State.RAW_STRING
                        i += 3
                    }
                    rawStrings && c == '`' -> {
                        state = State.BACKTICK_IDENTIFIER
                        i++
                    }
                    c == '"' || c == '\'' -> {
                        state = State.STRING
                        quote = c
                        i++
                    }
                    else -> i++
                }
                State.STRING -> when {
                    c == '\\' -> i += 2
                    c == quote -> {
                        state = State.CODE
                        i++
                    }
                    else -> i++
                }
                State.RAW_STRING -> if (text.startsWith(TRIPLE_QUOTE, i)) {
                    state = State.CODE
                    i += 3
                } else {
                    i++
                }
                State.BACKTICK_IDENTIFIER -> {
                    if (c == '`') state = State.CODE
                    i++
                }
            }
        }
        return comments
    }

    private fun scanPython(text: String): List<SourceComment> {
        val comments = mutableListOf<SourceComment>()
        var i = 0
        var state = State.CODE
        var quote = ' '
        var triple = false
        while (i < text.length) {
            val c = text[i]
            when (state) {
                State.CODE -> when {
                    c == '#' -> {
                        val end = lineEnd(text, i + 1)
                        comments += SourceComment(i, end, SourceComment.Kind.LINE, text.substring(i, end))
                        i = end
                    }
                    text.startsWith(TRIPLE_QUOTE, i) || text.startsWith(TRIPLE_SINGLE_QUOTE, i) -> {
                        state = State.STRING
                        quote = c
                        triple = true
                        i += 3
                    }
                    c == '"' || c == '\'' -> {
                        state = State.STRING
                        quote = c
                        triple = false
                        i++
                    }
                    else -> i++
                }
                State.STRING -> when {
                    triple && text.startsWith(if (quote == '"') TRIPLE_QUOTE else TRIPLE_SINGLE_QUOTE, i) -> {
                        state = State.CODE
                        i += 3
                    }
                    !triple && c == '\\' -> i += 2
                    !triple && c == quote -> {
                        state = State.CODE
                        i++
                    }
                    else -> i++
                }
                State.RAW_STRING -> i++
                State.BACKTICK_IDENTIFIER -> i++
            }
        }
        return comments
    }

    private fun scanHash(text: String, properties: Boolean = false, hashAnywhere: Boolean = false): List<SourceComment> {
        val comments = mutableListOf<SourceComment>()
        var i = 0
        var state = State.CODE
        var quote = ' '
        var heredoc: String? = null
        var lineStart = true
        while (i < text.length) {
            val c = text[i]
            if (heredoc != null) {
                if (lineStart) {
                    val end = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    if (text.substring(i, end).trim() == heredoc) heredoc = null
                    lineStart = false
                    i = end
                    continue
                }
                if (c == '\n') lineStart = true
                i++
                continue
            }
            when (state) {
                State.CODE -> {
                    val boundary = i == 0 || text[i - 1] in " \t\r\n"
                    if ((c == '#' && (hashAnywhere || boundary)) || (properties && c == '!' && boundary)) {
                        val end = lineEnd(text, i + 1)
                        comments += SourceComment(i, end, SourceComment.Kind.LINE, text.substring(i, end))
                        i = end
                        continue
                    }
                    if (c == '"' || c == '\'') {
                        state = State.STRING
                        quote = c
                        i++
                        continue
                    }
                    if (!properties && text.startsWith("<<", i)) {
                        val match = HEREDOC_REGEX.find(text.substring(i))
                        if (match != null) heredoc = match.groupValues[1]
                    }
                    lineStart = nextLineStart(c, lineStart)
                    i++
                }
                State.STRING -> {
                    when {
                        c == '\\' -> i += 2
                        c == quote -> {
                            state = State.CODE
                            i++
                        }
                        else -> {
                            lineStart = nextLineStart(c, lineStart)
                            i++
                        }
                    }
                }
                State.RAW_STRING -> i++
                State.BACKTICK_IDENTIFIER -> i++
            }
        }
        return comments
    }

    private fun scanPowerShell(text: String): List<SourceComment> {
        val comments = mutableListOf<SourceComment>()
        var i = 0
        var state = State.CODE
        var quote = ' '
        while (i < text.length) {
            val c = text[i]
            when (state) {
                State.CODE -> when {
                    text.startsWith("<#", i) -> {
                        val close = text.indexOf("#>", i + 2)
                        val end = if (close < 0) text.length else close + 2
                        comments += SourceComment(i, end, SourceComment.Kind.BLOCK, text.substring(i, end))
                        i = end
                    }
                    c == '#' -> {
                        val end = lineEnd(text, i + 1)
                        comments += SourceComment(i, end, SourceComment.Kind.LINE, text.substring(i, end))
                        i = end
                    }
                    c == '"' || c == '\'' -> {
                        state = State.STRING
                        quote = c
                        i++
                    }
                    else -> i++
                }
                State.STRING -> when {
                    c == '`' -> i += 2
                    c == quote -> {
                        state = State.CODE
                        i++
                    }
                    else -> i++
                }
                State.RAW_STRING -> i++
                State.BACKTICK_IDENTIFIER -> i++
            }
        }
        return comments
    }

    private fun scanLua(text: String): List<SourceComment> {
        val comments = mutableListOf<SourceComment>()
        var i = 0
        var state = State.CODE
        var quote = ' '
        while (i < text.length) {
            val c = text[i]
            when (state) {
                State.CODE -> when {
                    text.startsWith("--[[", i) -> {
                        val close = text.indexOf("]]", i + 4)
                        val end = if (close < 0) text.length else close + 2
                        comments += SourceComment(i, end, SourceComment.Kind.BLOCK, text.substring(i, end))
                        i = end
                    }
                    text.startsWith("--", i) -> {
                        val end = lineEnd(text, i + 2)
                        comments += SourceComment(i, end, SourceComment.Kind.LINE, text.substring(i, end))
                        i = end
                    }
                    text.startsWith("[[", i) -> {
                        state = State.RAW_STRING
                        i += 2
                    }
                    c == '"' || c == '\'' -> {
                        state = State.STRING
                        quote = c
                        i++
                    }
                    else -> i++
                }
                State.STRING -> when {
                    c == '\\' -> i += 2
                    c == quote -> {
                        state = State.CODE
                        i++
                    }
                    else -> i++
                }
                State.RAW_STRING -> if (text.startsWith("]]", i)) {
                    state = State.CODE
                    i += 2
                } else {
                    i++
                }
                State.BACKTICK_IDENTIFIER -> i++
            }
        }
        return comments
    }

    private fun scanBatch(text: String): List<SourceComment> {
        val comments = mutableListOf<SourceComment>()
        var offset = 0
        for (line in text.split('\n')) {
            val logical = line.removeSuffix("\r")
            val trimmed = logical.trim()
            if (trimmed.startsWith("::") ||
                trimmed.equals("rem", true) ||
                trimmed.startsWith("rem ", true) ||
                trimmed.equals("@rem", true) ||
                trimmed.startsWith("@rem ", true)
            ) {
                val start = offset + logical.length - logical.trimStart().length
                val end = offset + logical.length
                comments += SourceComment(start, end, SourceComment.Kind.LINE, text.substring(start, end))
            }
            offset += line.length + 1
        }
        return comments
    }

    private fun scanXml(text: String): List<SourceComment> {
        val comments = mutableListOf<SourceComment>()
        var index = 0
        while (true) {
            val start = text.indexOf("<!--", index)
            if (start < 0) return comments
            val close = text.indexOf("-->", start + 4)
            val end = if (close < 0) text.length else close + 3
            comments += SourceComment(start, end, SourceComment.Kind.BLOCK, text.substring(start, end))
            index = end
        }
    }

    private fun lineEnd(text: String, start: Int): Int {
        var end = start
        while (end < text.length && text[end] != '\n' && text[end] != '\r') end++
        return end
    }

    private fun nextLineStart(c: Char, current: Boolean): Boolean = when {
        c == '\n' -> true
        c != ' ' && c != '\t' && c != '\r' -> false
        else -> current
    }

    private enum class State { CODE, STRING, RAW_STRING, BACKTICK_IDENTIFIER }

    private const val TRIPLE_QUOTE = "\"\"\""
    private const val TRIPLE_SINGLE_QUOTE = "'''"
    private val HEREDOC_REGEX = Regex("<<-?\\s*[\"']?([A-Za-z_][A-Za-z0-9_]*)")
}
