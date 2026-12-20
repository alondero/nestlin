package com.github.alondero.nestlin.lint

import com.github.alondero.nestlin.SaveState
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.streams.toList

internal object SaveStateStreamScanner {
    private data class FunctionInfo(
        val name: String,
        val params: String,
        val start: Int,
        val end: Int,
        val declarationIndex: Int,
    )

    private data class Event(val type: String, val versionGuard: String)
    private data class ScanResult(val errors: List<String>, val statePairs: Int)
    private data class PositionedEvent(val position: Double, val event: Event)
    private data class GuardSpan(val start: Int, val end: Int, val condition: String)

    fun scanProductionTree(root: Path = Paths.get("src/main/kotlin")): List<String> {
        require(Files.isDirectory(root)) { "Production source root does not exist: $root" }
        val errors = mutableListOf<String>()
        var statePairs = 0
        Files.walk(root).use { stream ->
            stream.filter { it.toString().endsWith(".kt") }
                .toList()
                .sortedBy { it.toString() }
                .forEach {
                    val result = scanSourceDetailed(Files.readString(it), it.toString())
                    errors.addAll(result.errors)
                    statePairs += result.statePairs
                }
        }
        if (statePairs < MINIMUM_PRODUCTION_STATE_PAIRS) {
            errors += "Production scan inspected only $statePairs save/load pairs; expected at least $MINIMUM_PRODUCTION_STATE_PAIRS"
        }
        return errors
    }

    fun scanSource(source: String, fileName: String = "<test>"): List<String> =
        scanSourceDetailed(source, fileName).errors

    private fun scanSourceDetailed(source: String, fileName: String): ScanResult {
        val clean = scrub(source)
        val functions = parseFunctions(clean)
        val stateFunctions = functions.mapNotNull { function ->
            when {
                function.name in setOf("saveState", "save", "saveRamState", "serialize") && function.params.contains("DataOutput") -> true to function
                function.name in setOf("loadState", "load", "loadRamState", "deserialize") && function.params.contains("DataInput") -> false to function
                else -> null
            }
        }.sortedBy { it.second.declarationIndex }

        val errors = mutableListOf<String>()
        val pairs = mutableListOf<Pair<FunctionInfo, FunctionInfo>>()
        val pendingSaves = ArrayDeque<FunctionInfo>()
        for ((isSave, function) in stateFunctions) {
            if (isSave) {
                pendingSaves.addLast(function)
            } else if (pendingSaves.isNotEmpty()) {
                pairs.add(pendingSaves.removeFirst() to function)
            } else {
                errors.add("$fileName: loadState/load has no preceding saveState/save")
            }
        }
        pendingSaves.forEach { errors.add("$fileName: ${it.name} has no corresponding load method") }

        for ((save, load) in pairs) {
            val saveVariable = streamVariable(save.params, "DataOutput")
            val loadVariable = streamVariable(load.params, "DataInput")
            if (saveVariable == null || loadVariable == null) {
                errors.add("$fileName:${save.name}/${load.name}: could not identify stream parameter names")
                continue
            }
            val saveEvents = extractEvents(clean, functions, save.start, save.end, saveVariable)
            val loadEvents = stripTrailingLegacyLoadEvents(
                saveEvents,
                extractEvents(clean, functions, load.start, load.end, loadVariable),
            )
            errors.addAll(compareEvents("$fileName:${save.name}/${load.name}", saveEvents, loadEvents))
        }
        return ScanResult(errors, pairs.size)
    }

    private fun compareEvents(prefix: String, saveEvents: List<Event>, loadEvents: List<Event>): List<String> {
        if (saveEvents == loadEvents) return emptyList()
        val common = saveEvents.zip(loadEvents).takeWhile { it.first == it.second }.size
        if (common < saveEvents.size && common < loadEvents.size) {
            val save = saveEvents[common]
            val load = loadEvents[common]
            if (save.type == load.type) {
                return listOf(
                    "$prefix: version guard mismatch at stream operation ${common + 1}: " +
                        "write guard '${save.versionGuard}' differs from read guard '${load.versionGuard}'",
                )
            }
            return listOf(
                "$prefix: order/type mismatch at stream operation ${common + 1}: " +
                    "write${save.type} is mirrored by read${load.type}",
            )
        }
        if (saveEvents.size > loadEvents.size) {
            val missing = saveEvents[loadEvents.size]
            return listOf(
                "$prefix: missing read for write${missing.type}; " +
                    "save has ${saveEvents.size} operations but load has ${loadEvents.size}",
            )
        }
        val extra = loadEvents[saveEvents.size]
        return listOf(
            "$prefix: extra read${extra.type}; save has ${saveEvents.size} operations but load has ${loadEvents.size}",
        )
    }

    private fun stripTrailingLegacyLoadEvents(saveEvents: List<Event>, loadEvents: List<Event>): List<Event> {
        var end = loadEvents.size
        while (end > saveEvents.size && isLegacyLoadGuard(loadEvents[end - 1].versionGuard)) end--
        return loadEvents.subList(0, end)
    }

    private fun isLegacyLoadGuard(guard: String): Boolean {
        val match = Regex("version\\s*==\\s*(\\d+)").find(guard) ?: return false
        return match.groupValues[1].toInt() < SaveState.VERSION
    }

    private fun extractEvents(
        clean: String,
        functions: List<FunctionInfo>,
        start: Int,
        end: Int,
        streamVariable: String,
        depth: Int = 0,
    ): List<Event> {
        if (depth > 8) return emptyList()
        val body = stripCatchBlocks(clean.substring(start, end))
        val guards = versionGuardSpans(body)
        val positioned = mutableListOf<PositionedEvent>()

        val primitiveRe = Regex(
            "\\b" + Regex.escape(streamVariable) + "\\s*\\.\\s*" +
                "(writeBoolean|writeByte|writeShort|writeInt|writeLong|writeFloat|writeDouble|writeChar|writeUTF|write|" +
                "readBoolean|readByte|readUnsignedByte|readShort|readUnsignedShort|readInt|readLong|readFloat|" +
                "readDouble|readChar|readUTF|readFully|readEnum)\\b",
        )
        for (match in primitiveRe.findAll(body)) {
            positioned += PositionedEvent(
                match.range.first.toDouble(),
                Event(normalizePrimitive(match.groupValues[1]), guardAt(guards, match.range.first)),
            )
        }

        for (match in STATE_CALL_RE.findAll(body)) {
            val target = match.groupValues[1].replace(" ", "").replace("?.", ".")
            val operation = match.groupValues[2]
            val kind = if (operation == "serialize" || operation == "deserialize") "SERDE" else "STATE"
            positioned += PositionedEvent(
                match.range.first.toDouble(),
                Event("CALL:$target:$kind", guardAt(guards, match.range.first)),
            )
        }

        val helpers = functions
            .filter { it.name !in STATE_METHOD_NAMES }
            .filter { it.params.contains("DataOutput") || it.params.contains("DataInput") }
            .associateBy { it.name }
        for ((name, helper) in helpers) {
            val invocationRe = Regex("(?<![.\\w])" + Regex.escape(name) + "\\s*\\(")
            for (match in invocationRe.findAll(body)) {
                val inherited = guardAt(guards, match.range.first)
                val helperVariable = streamVariable(helper.params, "DataOutput")
                    ?: streamVariable(helper.params, "DataInput")
                if (helperVariable != null) {
                    extractEvents(clean, functions, helper.start, helper.end, helperVariable, depth + 1)
                        .forEachIndexed { index, child ->
                            positioned += PositionedEvent(
                                match.range.first + 0.001 + index * 0.000001,
                                Event(child.type, combineGuards(inherited, child.versionGuard)),
                            )
                        }
                }
            }
        }

        return positioned.sortedBy { it.position }.map { it.event }
    }

    private fun streamVariable(params: String, type: String): String? =
        Regex("\\b([A-Za-z_][A-Za-z0-9_]*)\\s*:\\s*(?:java\\.io\\.)?" + type + "\\b")
            .find(params)
            ?.groupValues
            ?.get(1)

    private fun combineGuards(parent: String, child: String): String = when {
        parent.isEmpty() -> child
        child.isEmpty() || child == parent -> parent
        else -> "$parent && $child"
    }

    private fun guardAt(guards: List<GuardSpan>, position: Int): String =
        guards.filter { position >= it.start && position < it.end }
            .joinToString(" && ") { it.condition }

    private fun versionGuardSpans(body: String): List<GuardSpan> {
        val spans = mutableListOf<GuardSpan>()
        for (match in Regex("\\bif\\s*\\(").findAll(body)) {
            val openParen = body.indexOf('(', match.range.first)
            val closeParen = matchDelimiter(body, openParen, '(', ')')
            if (closeParen < 0) continue
            val rawCondition = body.substring(openParen + 1, closeParen)
            if (!rawCondition.contains("version", ignoreCase = true)) continue
            val condition = rawCondition.trim().replace(Regex("\\s+"), " ")
            var position = closeParen + 1
            while (position < body.length && body[position].isWhitespace()) position++
            if (position >= body.length) continue
            val end = if (body[position] == '{') {
                matchDelimiter(body, position, '{', '}') + 1
            } else {
                val newline = body.indexOf('\n', position)
                if (newline >= 0) newline else body.length
            }
            if (end > position) spans += GuardSpan(position, end, condition)
        }
        return spans
    }

    private fun normalizePrimitive(method: String): String = when (method) {
        "writeBoolean", "readBoolean" -> "Boolean"
        "writeByte", "readByte", "readUnsignedByte" -> "Byte"
        "writeShort", "readShort", "readUnsignedShort" -> "Short"
        "writeInt", "readInt", "readEnum" -> "Int"
        "writeLong", "readLong" -> "Long"
        "writeFloat", "readFloat" -> "Float"
        "writeDouble", "readDouble" -> "Double"
        "writeChar", "readChar" -> "Char"
        "write", "readFully" -> "Bytes"
        else -> method
    }

    private fun stripCatchBlocks(body: String): String {
        val result = StringBuilder()
        var cursor = 0
        while (true) {
            val match = Regex("\\bcatch\\s*\\(").find(body, cursor) ?: break
            result.append(body.substring(cursor, match.range.first))
            val openParen = body.indexOf('(', match.range.first)
            val closeParen = matchDelimiter(body, openParen, '(', ')')
            var openBrace = closeParen + 1
            while (openBrace < body.length && body[openBrace].isWhitespace()) openBrace++
            if (openBrace >= body.length || body[openBrace] != '{') {
                result.append(body.substring(match.range.first, openBrace))
                cursor = openBrace
                continue
            }
            val closeBrace = matchDelimiter(body, openBrace, '{', '}')
            result.append(" ".repeat(closeBrace + 1 - match.range.first))
            cursor = closeBrace + 1
        }
        result.append(body.substring(cursor))
        return result.toString()
    }

    private fun parseFunctions(source: String): List<FunctionInfo> {
        val result = mutableListOf<FunctionInfo>()
        var index = 0
        for (match in FUNCTION_RE.findAll(source)) {
            val name = match.groupValues[1]
            val openParen = source.indexOf('(', match.range.last)
            val closeParen = matchDelimiter(source, openParen, '(', ')')
            if (closeParen < 0) continue
            var cursor = closeParen + 1
            while (cursor < source.length && source[cursor] != '{' && source[cursor] != '=' && source[cursor] != '\n') cursor++
            if (cursor >= source.length || source[cursor] == '\n') continue
            val start: Int
            val end: Int
            if (source[cursor] == '{') {
                val closeBrace = matchDelimiter(source, cursor, '{', '}')
                if (closeBrace < 0) continue
                start = cursor + 1
                end = closeBrace
            } else {
                start = cursor + 1
                val newline = source.indexOf('\n', start)
                end = if (newline >= 0) newline else source.length
            }
            result += FunctionInfo(name, source.substring(openParen + 1, closeParen), start, end, index++)
        }
        return result
    }

    private fun matchDelimiter(source: String, open: Int, opening: Char, closing: Char): Int {
        if (open < 0 || open >= source.length || source[open] != opening) return -1
        var depth = 0
        for (index in open until source.length) {
            if (source[index] == opening) depth++
            if (source[index] == closing) {
                depth--
                if (depth == 0) return index
            }
        }
        return -1
    }

    private fun scrub(source: String): String {
        val chars = source.toCharArray()
        var index = 0
        while (index < source.length) {
            when {
                source.startsWith("//", index) -> {
                    val end = source.indexOf('\n', index).let { if (it >= 0) it else source.length }
                    for (i in index until end) chars[i] = ' '
                    index = end
                }
                source.startsWith("/*", index) -> {
                    val close = source.indexOf("*/", index + 2).let { if (it >= 0) it else source.length - 2 }
                    for (i in index..(close + 1).coerceAtMost(source.lastIndex)) {
                        if (chars[i] != '\n') chars[i] = ' '
                    }
                    index = close + 2
                }
                source.startsWith("\"\"\"", index) -> {
                    val close = source.indexOf("\"\"\"", index + 3).let { if (it >= 0) it else source.length - 3 }
                    for (i in index..(close + 2).coerceAtMost(source.lastIndex)) {
                        if (chars[i] != '\n') chars[i] = ' '
                    }
                    index = close + 3
                }
                source[index] == '"' -> {
                    chars[index] = ' '
                    index++
                    while (index < source.length) {
                        val current = source[index]
                        if (current != '\n') chars[index] = ' '
                        if (current == '\\') {
                            index++
                            if (index < source.length && source[index] != '\n') chars[index] = ' '
                        } else if (current == '"') {
                            index++
                            break
                        }
                        index++
                    }
                }
                source[index] == '\'' -> {
                    chars[index] = ' '
                    index++
                    while (index < source.length) {
                        val current = source[index]
                        if (current != '\n') chars[index] = ' '
                        if (current == '\\') {
                            index++
                            if (index < source.length && source[index] != '\n') chars[index] = ' '
                        } else if (current == '\'') {
                            index++
                            break
                        }
                        index++
                    }
                }
                else -> index++
            }
        }
        return chars.concatToString()
    }

    private const val MINIMUM_PRODUCTION_STATE_PAIRS = 40
    private val STATE_METHOD_NAMES = setOf("saveState", "loadState", "save", "load", "saveRamState", "loadRamState", "serialize", "deserialize")
    private val FUNCTION_RE = Regex("\\bfun\\s+(?:<[^>]*>\\s*)?([A-Za-z_][A-Za-z0-9_]*)\\s*\\(")
    private val STATE_CALL_RE = Regex(
        "\\b((?:super|[A-Za-z_][A-Za-z0-9_]*)(?:\\s*(?:\\.|\\?\\.)\\s*[A-Za-z_][A-Za-z0-9_]*)*)" +
            "\\s*(?:\\.|\\?\\.)\\s*(saveState|loadState|serialize|deserialize|save|load)\\s*\\(",
    )
}
