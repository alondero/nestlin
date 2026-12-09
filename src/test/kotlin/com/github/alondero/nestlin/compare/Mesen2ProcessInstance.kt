package com.github.alondero.nestlin.compare

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class Mesen2ProcessInstance internal constructor(
    private val rom: Path
) {
    private val sessionDir: Path = Files.createTempDirectory("mesen_session_")
    private val cmdFile: Path = sessionDir.resolve("cmd.txt")
    private val cmdTmpFile: Path = sessionDir.resolve("cmd.txt.tmp")
    private val doneFile: Path = sessionDir.resolve("done.txt")
    private val stderrFile: Path = sessionDir.resolve("mesen_stderr.log")

    private val scriptBaseName: String = scriptBaseName(rom)
    private val scriptFileName: String = "$scriptBaseName.lua"
    private val scriptDataDir: Path = Mesen2Session.mesen2Path().parent
        .resolve("LuaScriptData").resolve(scriptBaseName)
    private val stateJsonPath: Path = scriptDataDir.resolve("state.json")

    private val process: Process
    private val lock = ReentrantLock()
    private val nextSeq = AtomicLong(0)
    private var closed = false

    init {
        val mesen = Mesen2Session.mesen2Path()
        Files.writeString(sessionDir.resolve(scriptFileName), serverScript())

        val absoluteRom = rom.toAbsolutePath()
        process = ProcessBuilder(
            mesen.toString(),
            "--testRunner",
            "--doNotSaveSettings",
            sessionDir.resolve(scriptFileName).toAbsolutePath().toString(),
            absoluteRom.toString()
        ).apply {
            directory(mesen.parent.toFile())
            redirectError(ProcessBuilder.Redirect.to(stderrFile.toFile()))
            redirectOutput(ProcessBuilder.Redirect.INHERIT)
        }.start()

        waitForMarker(expectedSeq = -1L, expectedPrefix = "READY", timeoutMs = 10_000)
    }

    fun runToAndCaptureState(frame: Int): EmulatorStateSnapshot = lock.withLock {
        ensureOpen()
        val seq = nextSeq.getAndIncrement()
        sendCommand("RUNTO $seq $frame STATE")
        waitForMarker(seq, expectedPrefix = "DONE", timeoutMs = 30_000)
        val json = Files.readString(stateJsonPath)
        Mesen2StateJsonParser.parseMesen2State(json, rom.fileName.toString(), frame)
    }

    fun runToAndCaptureScreenshot(frame: Int, outPath: Path) = lock.withLock {
        ensureOpen()
        val seq = nextSeq.getAndIncrement()
        val absoluteOut = outPath.toAbsolutePath()
        sendCommand("RUNTO $seq $frame SHOT $absoluteOut")
        waitForMarker(seq, expectedPrefix = "DONE", timeoutMs = 30_000)
        if (!Files.exists(absoluteOut)) {
            throw Mesen2ScreenshotException(
                "Mesen2 screenshot not found at $absoluteOut. " +
                "I/O access may not be enabled in Script → Settings."
            )
        }
    }

    fun isAlive(): Boolean = !closed && process.isAlive

    fun close(force: Boolean = false) {
        lock.withLock {
            if (closed) return
            closed = true
            runCatching {
                if (force) {
                    process.destroyForcibly()
                    return@runCatching
                }
                sendCommand("QUIT -1")
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                }
            }
            runCatching { sessionDir.toFile().deleteRecursively() }
        }
    }

    private fun ensureOpen() {
        check(!closed) { "Mesen2ProcessInstance for $rom is closed" }
        if (!process.isAlive) {
            throw Mesen2ExecutionException(
                "Mesen2 process for $rom died (exit code ${process.exitValue()}). " +
                "Check test output for the Lua error.${stderrTailSuffix()}"
            )
        }
    }

    private fun sendCommand(cmd: String) {
        Files.writeString(cmdTmpFile, cmd)
        try {
            Files.move(cmdTmpFile, cmdFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(cmdTmpFile, cmdFile, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun waitForMarker(
        expectedSeq: Long,
        expectedPrefix: String,
        timeoutMs: Long
    ) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        var lastSeen = ""
        while (System.nanoTime() < deadline) {
            if (!process.isAlive) {
                throw Mesen2ExecutionException(
                    "Mesen2 process for $rom died while waiting for $expectedPrefix " +
                    "(exit ${process.exitValue()}). Last done.txt contents: $lastSeen" +
                    stderrTailSuffix()
                )
            }
            if (Files.exists(doneFile)) {
                lastSeen = runCatching { Files.readString(doneFile).trim() }.getOrDefault("")
                if (matchesMarker(lastSeen, expectedSeq, expectedPrefix)) {
                    if (lastSeen.startsWith("DONE $expectedSeq ERR ")) {
                        val msg = lastSeen.removePrefix("DONE $expectedSeq ERR ")
                        throw Mesen2ExecutionException("Mesen2 Lua script error: $msg")
                    }
                    return
                }
            }
            Thread.sleep(5)
        }
        throw Mesen2ExecutionException(
            "Mesen2 timed out waiting for $expectedPrefix on $rom after ${timeoutMs}ms. " +
            "Last done.txt contents: ${if (lastSeen.isEmpty()) "<none>" else lastSeen}" +
            stderrTailSuffix()
        )
    }

    private fun stderrTailSuffix(maxLines: Int = 8): String {
        val lines = runCatching { Files.readAllLines(stderrFile) }.getOrDefault(emptyList())
            .filter { it.isNotBlank() }
        if (lines.isEmpty()) return ""
        return "\nMesen2 stderr (last ${minOf(maxLines, lines.size)} lines):\n" +
            lines.takeLast(maxLines).joinToString("\n")
    }

    private fun matchesMarker(seen: String, expectedSeq: Long, expectedPrefix: String): Boolean {
        if (expectedSeq < 0) return seen == expectedPrefix
        if (!seen.startsWith("$expectedPrefix $expectedSeq ")) return false
        return seen == "$expectedPrefix $expectedSeq OK" || seen.startsWith("$expectedPrefix $expectedSeq ERR ")
    }

    private fun serverScript(): String {
        val absCmd = cmdFile.toAbsolutePath().toString().replace("\\", "/")
        val absDone = doneFile.toAbsolutePath().toString().replace("\\", "/")
        return """
-- Session server for issue #61: long-running Mesen2 process polled via cmd.txt.
-- Generated by Mesen2ProcessInstance.

local frame = 0
local pending = nil
local nmiThisFrame = 0
local irqThisFrame = 0

local cmdFile = "@@ABS_CMD@@"
local doneFile = "@@ABS_DONE@@"

local function writeMarker(text)
    local f = io.open(doneFile, "w")
    if f then f:write(text); f:close() end
end

local function readCommand()
    local f = io.open(cmdFile, "r")
    if not f then return nil end
    local content = f:read("*l")
    f:close()
    if content then os.remove(cmdFile) end
    return content
end

local function writeState()
    local s = emu.getState()

    local function n(k)
        if s[k] == nil then return 0 else return s[k] end
    end
    local function b(k)
        if s[k] then return 1 else return 0 end
    end
    local function nz(k)
        local v = s[k]
        if type(v) == "number" and v ~= 0 then return 1 else return 0 end
    end

    -- Rebuild PPUCTRL/MASK/STATUS from decomposed getState booleans so they
    -- line up with Nestlin's raw $2000/$2001/$2002.
    local control = b("ppu.control.nmiOnVerticalBlank") * 128
        + b("ppu.control.largeSprites") * 32
        + nz("ppu.control.backgroundPatternAddr") * 16
        + nz("ppu.control.spritePatternAddr") * 8
        + b("ppu.control.verticalWrite") * 4
        + (math.floor(n("ppu.tmpVideoRamAddr") / 1024) % 4)
    local mask = b("ppu.mask.grayscale")
        + b("ppu.mask.backgroundMask") * 2
        + b("ppu.mask.spriteMask") * 4
        + b("ppu.mask.backgroundEnabled") * 8
        + b("ppu.mask.spritesEnabled") * 16
        + b("ppu.mask.intensifyRed") * 32
        + b("ppu.mask.intensifyGreen") * 64
        + b("ppu.mask.intensifyBlue") * 128
    local ppuStatus = b("ppu.statusFlags.spriteOverflow") * 32
        + b("ppu.statusFlags.sprite0Hit") * 64
        + b("ppu.statusFlags.verticalBlank") * 128

    local function dumpMem(memType, size)
        local parts = {}
        for i = 0, size - 1 do
            parts[#parts + 1] = i .. ":" .. emu.read(i, memType)
        end
        return "{" .. table.concat(parts, ",") .. "}"
    end
    local function dumpPalette()
        local parts = {}
        for i = 0, 31 do
            parts[#parts + 1] = i .. ":" .. n("ppu.paletteRam" .. i)
        end
        return "{" .. table.concat(parts, ",") .. "}"
    end

    local json = "{" ..
        "\"pc\":" .. n("cpu.pc") .. "," ..
        "\"a\":" .. n("cpu.a") .. "," ..
        "\"x\":" .. n("cpu.x") .. "," ..
        "\"y\":" .. n("cpu.y") .. "," ..
        "\"sp\":" .. n("cpu.sp") .. "," ..
        "\"status\":" .. n("cpu.ps") .. "," ..
        "\"cycleCount\":" .. n("cpu.cycleCount") .. "," ..
        "\"scanline\":" .. n("ppu.scanline") .. "," ..
        "\"ppuCycle\":" .. n("ppu.cycle") .. "," ..
        "\"ppuFrameCount\":" .. n("ppu.frameCount") .. "," ..
        "\"control\":" .. control .. "," ..
        "\"mask\":" .. mask .. "," ..
        "\"ppuStatus\":" .. ppuStatus .. "," ..
        "\"nmiCountLastFrame\":" .. nmiThisFrame .. "," ..
        "\"irqCountLastFrame\":" .. irqThisFrame .. "," ..
        "\"cpuRam\":" .. dumpMem(emu.memType.nesInternalRam, 2048) .. "," ..
        "\"oam\":" .. dumpMem(emu.memType.nesSpriteRam, 256) .. "," ..
        "\"chr\":" .. dumpMem(emu.memType.nesPpuMemory, 8192) .. "," ..
        "\"paletteRam\":" .. dumpPalette() ..
    "}"

    local fullPath = emu.getScriptDataFolder() .. "/state.json"
    local f = io.open(fullPath, "w")
    if not f then error("could not open " .. fullPath .. " for write") end
    f:write(json)
    f:close()
end

local function writeScreenshot(outpath)
    local ok, data = pcall(emu.takeScreenshot)
    if not ok or not data then error("emu.takeScreenshot failed: " .. tostring(data)) end
    local f = io.open(outpath, "wb")
    if not f then error("could not open " .. outpath .. " for write") end
    f:write(data)
    f:close()
end

local function onNmi()
    nmiThisFrame = nmiThisFrame + 1
end
local function onIrq()
    irqThisFrame = irqThisFrame + 1
end
-- onReset intentionally does NOT clear `pending`: when emu.reset() is called
-- from the RUNTO handler, the reset event fires synchronously and onReset
-- would wipe the just-set pending before the next endFrame can match it.
-- The RUNTO handler resets frame and counters itself after emu.reset().
local function onReset()
    nmiThisFrame = 0
    irqThisFrame = 0
end

-- onEndFrame body is inlined below — Mesen2's Lua parser appears to have
-- trouble with single-line local functions containing if/then/else, and
-- we avoid forward references to globals that aren't yet defined.
local function onEndFrame()
    frame = frame + 1

    if pending and frame == pending.frame then
        local ok, err = pcall(function()
            if pending.type == "STATE" then
                writeState()
            elseif pending.type == "SHOT" then
                writeScreenshot(pending.outpath)
            end
        end)
        if ok then
            writeMarker("DONE " .. pending.seq .. " OK")
        else
            writeMarker("DONE " .. pending.seq .. " ERR " .. tostring(err))
        end
        pending = nil
    end

    -- Reset per-frame interrupt counters AFTER capture so captured counts
    -- reflect only frame N (not frame N+1's early NMIs).
    nmiThisFrame = 0
    irqThisFrame = 0

    local cmd = readCommand()
    if not cmd then return end

    local verb = string.match(cmd, "^%S+")
    if verb == "RESET" then
        emu.reset()
        frame = 0
        pending = nil
        nmiThisFrame = 0
        irqThisFrame = 0
    elseif verb == "QUIT" then
        local seqStr = string.match(cmd, "^QUIT%s+(%S+)")
        local seq = tonumber(seqStr) or -1
        writeMarker("QUIT " .. seq .. " OK")
        emu.stop(0)
    elseif verb == "RUNTO" then
        local seq, target, ctype, outpath = string.match(cmd, "^RUNTO%s+(%S+)%s+(%S+)%s+(%S+)%s*(.*)$")
        seq = tonumber(seq)
        target = tonumber(target)
        if not seq or not target or not ctype then
            writeMarker("RUNTO ERR malformed: " .. cmd)
            return
        end
        -- Always reset before a new capture so the frame counter starts at 0
        -- (matches the per-test-process semantics of the old Mesen2StateCapturer).
        emu.reset()
        frame = 0
        nmiThisFrame = 0
        irqThisFrame = 0
        pending = { seq = seq, frame = target, type = ctype, outpath = outpath }
    else
        writeMarker("ERR unknown verb: " .. tostring(verb))
    end
end

emu.addEventCallback(onNmi, emu.eventType.nmi)
emu.addEventCallback(onIrq, emu.eventType.irq)
emu.addEventCallback(onReset, emu.eventType.reset)
emu.addEventCallback(onEndFrame, emu.eventType.endFrame)

writeMarker("READY")
""".trimIndent()
            .replace("@@ABS_CMD@@", absCmd)
            .replace("@@ABS_DONE@@", absDone)
    }

    companion object {
        internal fun scriptBaseName(rom: Path): String =
            "session_server_" + rom.fileName.toString().replace(Regex("[^a-zA-Z0-9]"), "_")
    }
}
