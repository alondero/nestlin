package com.github.alondero.nestlin.cli

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.apu.AudioHealthObserver
import com.github.alondero.nestlin.session.GameSessionCoordinator
import com.github.alondero.nestlin.session.NativeRetroAchievementsService
import com.github.alondero.nestlin.session.RaLatencyTracker
import com.github.alondero.nestlin.session.RetroAchievementsService
import com.github.alondero.nestlin.session.RetroAchievementsServiceFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

object RaBench {

    data class Result(
        val frames: Int,
        val totalMillis: Long,
        val framesPerSecond: Double,
        val p95Micros: Double,
        val budgetBreaches: Int,
        val silentReadsMeasured: Long,
        val usingNativeService: Boolean,
    ) {
        val meetsBudget: Boolean get() = !usingNativeService || budgetBreaches == 0
    }

    fun run(
        out: Appendable = System.out,
        romPath: Path,
        frames: Int = 1000,
        warmupFrames: Int = 120,
    ): Result {
        require(frames > 0) { "frames must be positive" }
        require(warmupFrames >= 0) { "warmupFrames must be non-negative" }

        out.appendLine("RA-BENCH: rom=$romPath frames=$frames warmup=$warmupFrames")

        val romBytes = Files.readAllBytes(romPath)
        val nestlin = Nestlin()
        nestlin.loadBytes(romBytes, displayName = romPath.fileName.toString())
        val service = RetroAchievementsServiceFactory.create()
        val coord = GameSessionCoordinator(nestlin, service)

        val audioObserver = AudioHealthObserver()
        val audioSource = audioObserver.wrap(nestlin.apu)

        val tracker: RaLatencyTracker? = (service as? NativeRetroAchievementsService)?.let { svc ->
            RaLatencyTracker().also { svc.latencyTracker = it }
        }
        val usingNativeService = tracker != null

        tickFrames(nestlin, warmupFrames, audioSource)
        tracker?.reset()
        audioObserver.reset()

        val start = System.nanoTime()
        tickFrames(nestlin, frames, audioSource)
        val totalNanos = System.nanoTime() - start

        val silentReadsMeasured = audioObserver.silentReads()
        coord.shutdown()

        val p95Micros = if (tracker != null) tracker.p95Nanos() / 1_000.0 else 0.0
        val breaches = if (tracker != null) {
            tracker.budgetBreaches(RaLatencyTracker.DEFAULT_BUDGET_NANOS)
        } else 0

        val result = Result(
            frames = frames,
            totalMillis = totalNanos / 1_000_000L,
            framesPerSecond = if (totalNanos > 0) frames.toDouble() * 1_000_000_000.0 / totalNanos else 0.0,
            p95Micros = p95Micros,
            budgetBreaches = breaches,
            silentReadsMeasured = silentReadsMeasured,
            usingNativeService = usingNativeService,
        )

        out.appendLine(
            "RESULT frames=${result.frames} " +
                "wallClockMs=${result.totalMillis} " +
                "fps=%.2f ".format(result.framesPerSecond) +
                "p95Micros=%.1f ".format(result.p95Micros) +
                "budgetBreaches=${result.budgetBreaches} " +
                "silentReads(measured)=$silentReadsMeasured " +
                "service=${if (usingNativeService) "native" else "noop"}"
        )
        out.appendLine("BUDGET: ${if (result.meetsBudget) "PASS" else "FAIL"} " +
            "(1ms p95 — issue #273 AC)")

        return result
    }

    private fun tickFrames(
        nestlin: Nestlin,
        frames: Int,
        audioSource: AudioHealthObserver.AudioSampleSource,
    ) {
        var completed = 0
        while (completed < frames) {
            nestlin.stepCpuCycle()
            audioSource.getAudioSamples()
            if (nestlin.ppu.frameJustCompleted()) {
                completed++
            }
        }
    }

    val USAGE = """
        usage: nestlin ra-bench --rom <path> [--frames N] [--warmup M]

          --rom <path>    path to a .nes ROM (required; nestest.nes works)
          --frames N      number of measured frames (default: 1000)
          --warmup M      warmup frames discarded before measurement (default: 120)

        Reports p95 per-frame RA evaluation latency in microseconds,
        total throughput (frames/sec), and silent-reads count over
        the measured window. Exits 0 when p95 < 1 ms (or service was
        NoOp so p95 wasn't measurable), 1 otherwise.
    """.trimIndent()
}

object RaBenchCli {
    fun main(args: List<String>, out: Appendable = System.out): Int {
        var romPath: Path? = null
        var frames = 1000
        var warmup = 120
        var i = 0
        while (i < args.size) {
            when (val arg = args[i]) {
                "--rom" -> {
                    val v = args.getOrNull(++i) ?: return usage(out, "--rom requires a value")
                    romPath = Paths.get(v)
                }
                "--frames" -> {
                    val v = args.getOrNull(++i) ?: return usage(out, "--frames requires a value")
                    frames = v.toIntOrNull()?.takeIf { it > 0 }
                        ?: return usage(out, "--frames must be a positive integer, got '$v'")
                }
                "--warmup" -> {
                    val v = args.getOrNull(++i) ?: return usage(out, "--warmup requires a value")
                    warmup = v.toIntOrNull()?.takeIf { it >= 0 }
                        ?: return usage(out, "--warmup must be a non-negative integer, got '$v'")
                }
                else -> {
                    if (arg.startsWith("--")) return usage(out, "unknown option '$arg'")
                    return usage(out, "unexpected positional argument '$arg'")
                }
            }
            i++
        }
        val path = romPath ?: return usage(out, "--rom is required")
        if (!Files.exists(path)) return usage(out, "--rom path does not exist: $path")
        val result = RaBench.run(out, path, frames, warmup)
        return if (result.meetsBudget) 0 else 1
    }

    private fun usage(out: Appendable, message: String): Int {
        out.appendLine("ERROR: $message")
        out.appendLine(RaBench.USAGE)
        return 2
    }
}

fun main(args: Array<String>) {
    kotlin.system.exitProcess(RaBenchCli.main(args.toList()))
}
