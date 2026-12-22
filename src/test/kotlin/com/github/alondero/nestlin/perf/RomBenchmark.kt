package com.github.alondero.nestlin.perf

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.Region
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.io.path.extension
import kotlin.io.path.name

object RomBenchmark {
    private const val STATE_INTERVAL = 60
    private const val REGION_PROPERTY = "nestlin.bench.region"
    private const val REWIND_PROPERTY = "nestlin.bench.rewind"

    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size >= 4) { "usage: bench|verify|child <rom-or-directory> <frames> <warmup> [golden-file]" }
        val source = Paths.get(args[1])
        val frames = args[2].toInt()
        val warmup = args[3].toInt()
        require(frames > 0 && warmup >= 0) { "frames must be positive and warmup non-negative" }
        when (args[0]) {
            "bench" -> bench(source, frames, warmup)
            "child" -> println(measure(source, frames, warmup))
            "verify" -> verify(source, frames, args.getOrNull(4)?.let { Paths.get(it) })
            else -> error("Unknown mode ${args[0]}")
        }
    }

    private fun roms(source: Path): List<Path> {
        require(Files.exists(source)) { "No such ROM or directory: $source" }
        if (Files.isRegularFile(source)) return listOf(source)
        val found = Files.walk(source).use { paths ->
            paths.filter { Files.isRegularFile(it) && it.extension.equals("nes", ignoreCase = true) }.sorted().toList()
        }
        require(found.isNotEmpty()) { "No .nes files under $source" }
        return found
    }

    private fun bench(source: Path, frames: Int, warmup: Int) {
        println("%-36s %6s %10s %10s %9s".format("rom", "mapper", "median ms", "p95 ms", "fps"))
        val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString()
        for (rom in roms(source)) {
            val process = ProcessBuilder(
                java, "-Xmx256m", "-XX:ActiveProcessorCount=2", "-cp", System.getProperty("java.class.path"),
                RomBenchmark::class.java.name, "child", rom.toString(), frames.toString(), warmup.toString(),
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val lines = process.inputStream.bufferedReader().use { it.readLines() }
            val exit = process.waitFor()
            println(if (exit == 0) lines.last() else "%-36s FAILED (exit %d)".format(rom.name, exit))
        }
    }

    private fun measure(rom: Path, frames: Int, warmup: Int): String {
        val emu = boot(rom)
        val audio = ShortArray(emu.getAudioBufferCapacity())
        repeat(warmup) { step(emu, it, audio) }
        val nanos = LongArray(frames)
        for (i in 0 until frames) {
            val start = System.nanoTime()
            step(emu, warmup + i, audio)
            nanos[i] = System.nanoTime() - start
        }
        val fps = frames * 1e9 / nanos.sum()
        nanos.sort()
        val mapper = requireNotNull(emu.loadedRom).gamePak.header.mapper
        return "%-36s %6d %10.3f %10.3f %9.0f".format(
            Locale.ROOT, rom.name.take(36), mapper, nanos[frames / 2] / 1e6, nanos[(frames * .95).toInt()] / 1e6, fps,
        )
    }

    private fun verify(source: Path, frames: Int, golden: Path?) {
        val roms = roms(source)
        val root = if (Files.isDirectory(source)) source else source.toAbsolutePath().parent
        val pool = Executors.newFixedThreadPool(maxOf(1, Runtime.getRuntime().availableProcessors() - 1))
        val actual = try {
            pool.invokeAll(roms.map { rom ->
                Callable { "${root.toAbsolutePath().relativize(rom.toAbsolutePath())}\t${fingerprint(rom, frames)}" }
            }).map { it.get() }
        } finally {
            pool.shutdown()
        }
        if (golden == null) {
            actual.forEach(::println)
            return
        }
        if (!Files.exists(golden)) {
            Files.write(golden, listOf("frames=$frames") + actual)
            println("Recorded ${actual.size} fingerprints in $golden")
            return
        }
        val recorded = Files.readAllLines(golden)
        check(recorded.first() == "frames=$frames") { "$golden was recorded with ${recorded.first()}, not frames=$frames" }
        val expected = recorded.drop(1).associate { it.substringBefore('\t') to it.substringAfter('\t') }
        val observed = actual.associate { it.substringBefore('\t') to it.substringAfter('\t') }
        val differences = (expected.keys + observed.keys).filter { expected[it] != observed[it] }
        differences.forEach { println("DIFF $it\n  expected ${expected[it]}\n  actual   ${observed[it]}") }
        check(differences.isEmpty()) { "${differences.size} of ${observed.size} ROM fingerprints differ" }
        println("All ${observed.size} ROM fingerprints match $golden")
    }

    private fun fingerprint(rom: Path, frames: Int): String {
        val video = MessageDigest.getInstance("SHA-256")
        val sound = MessageDigest.getInstance("SHA-256")
        val states = MessageDigest.getInstance("SHA-256")
        var completed = 0
        val outcome = try {
            val emu = boot(rom)
            val audio = ShortArray(emu.getAudioBufferCapacity())
            val rgb = ByteArray(256 * 240 * 3)
            for (frame in 0 until frames) {
                val samples = step(emu, frame, audio)
                hashFrame(emu, rgb, video)
                for (i in 0 until samples) {
                    sound.update((audio[i].toInt() ushr 8).toByte())
                    sound.update(audio[i].toByte())
                }
                completed++
                if (completed % STATE_INTERVAL == 0 || completed == frames) {
                    states.update(ByteArrayOutputStream().also { emu.saveState(it) }.toByteArray())
                }
            }
            "ok"
        } catch (failure: Exception) {
            failure::class.simpleName
        }
        val hex = HexFormat.of()
        return "$outcome@$completed video=${hex.formatHex(video.digest())} " +
            "audio=${hex.formatHex(sound.digest())} state=${hex.formatHex(states.digest())}"
    }

    private fun hashFrame(emu: Nestlin, rgb: ByteArray, digest: MessageDigest) {
        var offset = 0
        for (row in emu.ppu.publishedFrame.scanlines) {
            for (pixel in row) {
                rgb[offset++] = (pixel ushr 16).toByte()
                rgb[offset++] = (pixel ushr 8).toByte()
                rgb[offset++] = pixel.toByte()
            }
        }
        digest.update(rgb)
    }

    private fun boot(rom: Path): Nestlin {
        val emu = Nestlin()
        emu.config.rewindEnabled = java.lang.Boolean.getBoolean(REWIND_PROPERTY)
        emu.config.regionOverride = System.getProperty(REGION_PROPERTY)?.let(Region::valueOf)
        emu.loadBytes(Files.readAllBytes(rom), rom.name.substringBeforeLast('.'))
        emu.powerReset()
        return emu
    }

    private fun step(emu: Nestlin, frame: Int, audio: ShortArray): Int {
        emu.getController1().setButtonBitmap(scriptedButtons(frame))
        emu.runFrame()
        return emu.getAudioSamples(audio)
    }

    private fun scriptedButtons(frame: Int): Int {
        val start = if (frame % 120 in 60..63) 0x08 else 0
        val fire = if (frame % 32 < 8) 0x01 else 0
        val direction = 0x10 shl ((frame / 16 * 7 + frame / 128) and 3)
        return start or fire or (if (frame > 240) direction else 0)
    }
}
