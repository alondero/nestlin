package com.github.alondero.nestlin.cli

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.session.GameSessionCoordinator
import com.github.alondero.nestlin.session.NoOpRetroAchievementsService
import com.github.alondero.nestlin.movie.runOneFrame
import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ppu.RESOLUTION_HEIGHT
import com.github.alondero.nestlin.ppu.RESOLUTION_WIDTH
import com.github.alondero.nestlin.ui.FrameListener
import java.nio.file.Path
import java.nio.file.Paths

object BootCheck {

    const val EXIT_OK = 0
    const val EXIT_FAIL = 1
    const val EXIT_USAGE = 2
    const val EXIT_THREW = 3

    private const val BLANK_RATIO = 0.01
    private const val SPARSE_RATIO = 0.02
    const val DEFAULT_FRAMES = 120

    enum class Grade { PASS, WARN, FAIL }

    data class Options(val romPath: Path, val frames: Int = DEFAULT_FRAMES)

    data class Verdict(
        val grade: Grade,
        val reasons: List<String>,
        val loaded: Boolean,
        val mapperName: String?,
        val threw: Boolean,
        val threwMessage: String?,
        val framesRun: Int,
        val renderingEnabledByFrame: Int?,
        val maxNonBlankRatio: Double,
        val distinctPrgStates: Int,
        val distinctChrStates: Int,
        val nmiCount: Int,
        val irqCount: Int,
        val distinctFramePCs: Int,
    ) {
        val exitCode: Int
            get() = when {
                threw -> EXIT_THREW
                grade == Grade.FAIL -> EXIT_FAIL
                else -> EXIT_OK
            }
    }

    fun run(opts: Options, out: Appendable): Verdict {
        val verdict = try {
            evaluate(opts)
        } catch (t: Throwable) {
            failedToBoot(opts, threw = true, threwMessage = t.message ?: t.javaClass.simpleName, loaded = false)
        }
        report(opts, verdict, out)
        return verdict
    }

    private fun evaluate(opts: Options): Verdict {
        val nestlin = try {
            Nestlin().apply {
                config.speedThrottlingEnabled = false
                config.rewindEnabled = false
                GameSessionCoordinator(this, NoOpRetroAchievementsService).loadRom(opts.romPath)
            }
        } catch (t: Throwable) {
            return failedToBoot(opts, threw = true, threwMessage = t.message ?: t.javaClass.simpleName, loaded = false)
        }
        val mapper = nestlin.memory.mapper
            ?: return failedToBoot(opts, threw = false, threwMessage = null, loaded = false)

        val capture = FrameCapture().also { nestlin.addFrameListener(it) }

        var renderingEnabledByFrame: Int? = null
        var maxNonBlankRatio = 0.0
        val prgStates = linkedSetOf<String>()
        val chrStates = linkedSetOf<String>()
        val framePCs = linkedSetOf<Int>()
        var framesRun = 0
        var threwMessage: String? = null

        try {
            for (f in 1..opts.frames) {
                nestlin.runOneFrame()
                framesRun = f

                if (renderingEnabledByFrame == null && (nestlin.ppuMask() and RENDER_MASK) != 0) {
                    renderingEnabledByFrame = f
                }
                framePCs.add(nestlin.cpu.getCurrentPc().toInt() and 0xFFFF)

                val banks = mapper.snapshot()?.banks
                if (banks != null) {
                    prgStates.add(bankSignature(banks, "prg"))
                    chrStates.add(bankSignature(banks, "chr"))
                }

                capture.last?.let { maxNonBlankRatio = maxOf(maxNonBlankRatio, nonBlankRatio(it)) }
            }
        } catch (t: Throwable) {
            threwMessage = t.message ?: t.javaClass.simpleName
        }

        val (grade, reasons) = if (threwMessage != null) {
            Grade.FAIL to listOf("emulator threw at frame ${framesRun + 1} after loading $framesRun frame(s): $threwMessage")
        } else {
            gradeSignals(
                renderingEnabledByFrame = renderingEnabledByFrame,
                maxNonBlankRatio = maxNonBlankRatio,
                distinctPrgStates = prgStates.size,
                distinctChrStates = chrStates.size,
                distinctFramePCs = framePCs.size,
            )
        }

        return Verdict(
            grade = grade,
            reasons = reasons,
            loaded = true,
            mapperName = mapper.javaClass.simpleName,
            threw = threwMessage != null,
            threwMessage = threwMessage,
            framesRun = framesRun,
            renderingEnabledByFrame = renderingEnabledByFrame,
            maxNonBlankRatio = maxNonBlankRatio,
            distinctPrgStates = prgStates.size,
            distinctChrStates = chrStates.size,
            nmiCount = nestlin.cpu.nmiCount,
            irqCount = nestlin.cpu.irqCount,
            distinctFramePCs = framePCs.size,
        )
    }

    internal fun gradeSignals(
        renderingEnabledByFrame: Int?,
        maxNonBlankRatio: Double,
        distinctPrgStates: Int,
        distinctChrStates: Int,
        distinctFramePCs: Int,
    ): Pair<Grade, List<String>> {
        val rendered = renderingEnabledByFrame != null
        val reasons = mutableListOf<String>()
        if (!rendered && maxNonBlankRatio < BLANK_RATIO) {
            reasons += "rendering never enabled (PPUMASK bits 3/4 stayed 0) and every frame is blank " +
                "(maxNonBlankRatio=%.4f < %.2f) - the ROM did not boot to a picture".format(maxNonBlankRatio, BLANK_RATIO)
            return Grade.FAIL to reasons
        }
        if (rendered && maxNonBlankRatio < SPARSE_RATIO) reasons += "rendering enabled at frame " +
            "$renderingEnabledByFrame but the screen is almost empty (maxNonBlankRatio=%.4f) - " +
            "possible CHR-bank/mirroring bug".format(maxNonBlankRatio)
        if (distinctPrgStates <= 1 && distinctChrStates <= 1) reasons += "no bank ever moved during boot " +
            "(prgStates=$distinctPrgStates, chrStates=$distinctChrStates) - fine for a single-bank board, " +
            "suspicious for a banked one"
        if (distinctFramePCs <= 1) reasons += "program counter never advanced past one frame-boundary value - CPU may be wedged"
        return (if (reasons.isEmpty()) Grade.PASS else Grade.WARN) to reasons
    }

    private fun failedToBoot(opts: Options, threw: Boolean, threwMessage: String?, loaded: Boolean): Verdict {
        val reason = if (threw) "emulator threw while loading: ${threwMessage ?: "unknown"}"
        else "no mapper instantiated - ROM failed to load (bad header or unsupported mapper)"
        return Verdict(
            grade = Grade.FAIL, reasons = listOf(reason), loaded = loaded, mapperName = null,
            threw = threw, threwMessage = threwMessage, framesRun = 0, renderingEnabledByFrame = null,
            maxNonBlankRatio = 0.0, distinctPrgStates = 0, distinctChrStates = 0,
            nmiCount = 0, irqCount = 0, distinctFramePCs = 0,
        )
    }

    private fun nonBlankRatio(frame: Frame): Double {
        val counts = HashMap<Int, Int>(1024)
        var total = 0
        for (y in 0 until RESOLUTION_HEIGHT) {
            val line = frame.scanlines[y]
            for (x in 0 until RESOLUTION_WIDTH) {
                counts.merge(line[x], 1, Int::plus)
                total++
            }
        }
        if (total == 0) return 0.0
        val modal = counts.values.maxOrNull() ?: 0
        return (total - modal).toDouble() / total
    }

    private fun bankSignature(banks: Map<String, Int>, kind: String): String =
        banks.filterKeys { it.contains(kind, ignoreCase = true) }
            .toSortedMap()
            .entries.joinToString(",") { "${it.key}=${it.value}" }

    private fun report(opts: Options, v: Verdict, out: Appendable) {
        out.appendLine("rom=${opts.romPath}")
        out.appendLine("BOOTCHECK VERDICT: ${v.grade}")
        out.appendLine("  loaded             : ${v.loaded}${v.mapperName?.let { "   ($it)" } ?: ""}")
        out.appendLine("  threw              : ${v.threw}${v.threwMessage?.let { "   ($it)" } ?: ""}")
        out.appendLine("  framesRun          : ${v.framesRun}")
        out.appendLine("  renderingEnabledBy : ${v.renderingEnabledByFrame ?: "never"}")
        out.appendLine("  maxNonBlankRatio   : %.4f".format(v.maxNonBlankRatio))
        out.appendLine("  distinctPrgStates  : ${v.distinctPrgStates}")
        out.appendLine("  distinctChrStates  : ${v.distinctChrStates}")
        out.appendLine("  nmiCount           : ${v.nmiCount}    irqCount: ${v.irqCount}")
        out.appendLine("  distinctFramePCs   : ${v.distinctFramePCs}")
        if (v.reasons.isNotEmpty()) {
            out.appendLine("  notes:")
            v.reasons.forEach { out.appendLine("    - $it") }
        }
    }

    private const val RENDER_MASK = 0x18

    private class FrameCapture : FrameListener {
        var last: Frame? = null
        override fun frameUpdated(frame: Frame) { last = frame }
    }
}

object BootCheckCli {
    val USAGE = """
        usage: nestlin bootcheck <rom.nes> [--frames N]

          --frames N   number of frames to run before judging (default: ${BootCheck.DEFAULT_FRAMES})

        Prints a 'BOOTCHECK VERDICT: PASS|WARN|FAIL' block. No Mesen2 or ROM library needed.
        Exit codes: 0 pass/warn · 1 boot-failed · 2 usage · 3 emulator threw.
    """.trimIndent()

    fun main(args: List<String>, out: Appendable = System.out): Int {
        val positional = mutableListOf<String>()
        var frames = BootCheck.DEFAULT_FRAMES
        var i = 0
        while (i < args.size) {
            when (val arg = args[i]) {
                "--frames" -> {
                    val v = args.getOrNull(++i) ?: return usage(out, "--frames requires a value")
                    frames = v.toIntOrNull()?.takeIf { it > 0 } ?: return usage(out, "--frames must be a positive integer, got '$v'")
                }
                else -> {
                    if (arg.startsWith("--")) return usage(out, "unknown option '$arg'")
                    positional.add(arg)
                }
            }
            i++
        }
        if (positional.size != 1) return usage(out, "expected exactly one <rom.nes>, got ${positional.size}")
        return BootCheck.run(BootCheck.Options(Paths.get(positional[0]), frames), out).exitCode
    }

    private fun usage(out: Appendable, message: String): Int {
        out.appendLine("ERROR: $message")
        out.appendLine(USAGE)
        return BootCheck.EXIT_USAGE
    }
}

fun main(args: Array<String>) {
    kotlin.system.exitProcess(BootCheckCli.main(args.toList()))
}
