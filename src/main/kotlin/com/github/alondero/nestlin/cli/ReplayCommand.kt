package com.github.alondero.nestlin.cli

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.file.load
import com.github.alondero.nestlin.movie.Fm2Format
import com.github.alondero.nestlin.movie.Movie
import com.github.alondero.nestlin.movie.applyInputState
import com.github.alondero.nestlin.movie.configureMovieInputDevices
import com.github.alondero.nestlin.movie.loadMovieAnchorIfPresent
import com.github.alondero.nestlin.movie.runOneFrame
import com.github.alondero.nestlin.session.GameSessionCoordinator
import com.github.alondero.nestlin.session.NoOpRetroAchievementsService
import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ppu.RESOLUTION_HEIGHT
import com.github.alondero.nestlin.ppu.RESOLUTION_WIDTH
import com.github.alondero.nestlin.ui.FrameListener
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import javax.imageio.ImageIO

object ReplayCommand {

    const val EXIT_OK = 0
    const val EXIT_MISMATCH = 1
    const val EXIT_USAGE = 2
    const val EXIT_ERROR = 3

    data class Options(
        val romPath: Path,
        val moviePath: Path,
        val pngPath: Path?,
        val frameLimit: Int?,
        val expectState: String?,
        val expectFrame: String?,
        val verifyChecksum: Boolean,
    )

    data class Outcome(
        val exitCode: Int,
        val frames: Int,
        val stateHash: String,
        val frameHash: String,
        val pngPath: Path,
        val matched: Boolean?,
    )

    fun run(opts: Options, out: Appendable): Outcome {
        val movie = Fm2Format.read(Files.readString(opts.moviePath))

        if (opts.verifyChecksum && movie.romChecksum.isNotEmpty()) {
            val image = opts.romPath.load() ?: return usage(out, "Could not load ROM: ${opts.romPath}")
            val actual = Fm2Format.romChecksum(image)
            if (actual != movie.romChecksum) {
                return usage(
                    out,
                    "ROM checksum mismatch: movie expects ${movie.romChecksum}, " +
                        "but ${opts.romPath} hashes to $actual",
                )
            }
        }

        val playedFrames = opts.frameLimit?.coerceAtMost(movie.length) ?: movie.length

        val frame: Frame
        val stateHash: String
        try {
            frame = replay(opts, movie)
            stateHash = stateHash(opts, movie)
        } catch (t: Throwable) {
            out.appendLine("ERROR: emulator threw while replaying ${opts.moviePath}: ${t.message ?: t.javaClass.simpleName}")
            return Outcome(EXIT_ERROR, playedFrames, "", "", Path.of("."), null)
        }

        val pngPath = opts.pngPath ?: defaultPngPath(opts.moviePath)
        writePng(frame, pngPath)
        val frameHash = frameHash(frame)

        out.appendLine("rom=${opts.romPath}")
        out.appendLine("movie=${opts.moviePath}")
        out.appendLine("frames=$playedFrames")
        out.appendLine("state=$stateHash")
        out.appendLine("frame=$frameHash")
        out.appendLine("png=$pngPath")

        val matched = verify(opts, stateHash, frameHash, out)
        val exit = when (matched) {
            null -> EXIT_OK
            true -> EXIT_OK
            false -> EXIT_MISMATCH
        }
        return Outcome(exit, playedFrames, stateHash, frameHash, pngPath, matched)
    }

    private fun replay(opts: Options, movie: Movie): Frame {
        val nestlin = boot(opts.romPath)
        val captured = FrameCapture().also { nestlin.addFrameListener(it) }
        replayInto(nestlin, movie, opts.frameLimit)
        return captured.last ?: Frame()
    }

    private fun stateHash(opts: Options, movie: Movie): String {
        val nestlin = boot(opts.romPath)
        replayInto(nestlin, movie, opts.frameLimit)
        val buf = ByteArrayOutputStream()
        nestlin.saveState(buf)
        return sha256Hex(buf.toByteArray())
    }

    private fun boot(romPath: Path): Nestlin = Nestlin().apply {
        config.speedThrottlingEnabled = false
        config.rewindEnabled = false
        GameSessionCoordinator(this, NoOpRetroAchievementsService).loadRom(romPath)
    }

    private fun replayInto(nestlin: Nestlin, movie: Movie, frameLimit: Int?) {
        loadMovieAnchorIfPresent(nestlin, movie)
        configureMovieInputDevices(nestlin, movie)
        val rows = if (frameLimit != null) movie.inputs.take(frameLimit) else movie.inputs
        for (input in rows) {
            input.applyCommands(nestlin)
            input.applyInputState(nestlin)
            nestlin.runOneFrame()
        }
    }

    private fun verify(opts: Options, stateHash: String, frameHash: String, out: Appendable): Boolean? {
        if (opts.expectState == null && opts.expectFrame == null) return null
        var ok = true
        if (opts.expectState != null && opts.expectState != stateHash) {
            out.appendLine("MISMATCH state: expected ${opts.expectState} got $stateHash")
            ok = false
        }
        if (opts.expectFrame != null && opts.expectFrame != frameHash) {
            out.appendLine("MISMATCH frame: expected ${opts.expectFrame} got $frameHash")
            ok = false
        }
        if (ok) out.appendLine("OK: replay matches expected hashes")
        return ok
    }

    private fun usage(out: Appendable, message: String): Outcome {
        out.appendLine("ERROR: $message")
        return Outcome(EXIT_USAGE, 0, "", "", Path.of("."), null)
    }

    private fun defaultPngPath(moviePath: Path): Path {
        val name = moviePath.fileName.toString().substringBeforeLast('.')
        val parent = moviePath.parent ?: Path.of(".")
        return parent.resolve("$name.png")
    }

    private class FrameCapture : FrameListener {
        var last: Frame? = null
        override fun frameUpdated(frame: Frame) { last = frame }
    }

    private fun frameHash(frame: Frame): String {
        val md = MessageDigest.getInstance("SHA-256")
        val row = ByteArray(RESOLUTION_WIDTH * 3)
        for (y in 0 until RESOLUTION_HEIGHT) {
            var i = 0
            val line = frame.scanlines[y]
            for (x in 0 until RESOLUTION_WIDTH) {
                val rgb = line[x]
                row[i++] = (rgb ushr 16).toByte()
                row[i++] = (rgb ushr 8).toByte()
                row[i++] = rgb.toByte()
            }
            md.update(row)
        }
        return md.digest().toHex()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (b in this@toHex) {
            val v = b.toInt() and 0xFF
            append(HEX[v ushr 4])
            append(HEX[v and 0x0F])
        }
    }

    private fun writePng(frame: Frame, path: Path) {
        val image = BufferedImage(RESOLUTION_WIDTH, RESOLUTION_HEIGHT, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until RESOLUTION_HEIGHT) {
            for (x in 0 until RESOLUTION_WIDTH) {
                image.setRGB(x, y, frame.scanlines[y][x])
            }
        }
        path.parent?.let { Files.createDirectories(it) }
        ImageIO.write(image, "PNG", path.toFile())
    }

    private val HEX = "0123456789abcdef".toCharArray()
}
