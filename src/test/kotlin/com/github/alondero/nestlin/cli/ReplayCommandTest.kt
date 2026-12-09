package com.github.alondero.nestlin.cli

import com.github.alondero.nestlin.movie.Fm2Format
import com.github.alondero.nestlin.movie.Movie
import com.github.alondero.nestlin.movie.MovieInput
import com.github.alondero.nestlin.testutil.TestRoms
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.containsSubstring
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ReplayCommandTest {

    private val nestest: Path = TestRoms.nestestPath()

    private fun writeMovie(dir: Path, frames: Int, checksum: String = ""): Path {
        val movie = Movie(
            romFilename = "nestest.nes",
            romChecksum = checksum,
            inputs = (0 until frames).map { MovieInput(0, 0, 0) },
        )
        val path = dir.resolve("nestest.fm2")
        Files.writeString(path, Fm2Format.write(movie))
        return path
    }

    private fun options(
        dir: Path,
        moviePath: Path,
        expectState: String? = null,
        expectFrame: String? = null,
    ) = ReplayCommand.Options(
        romPath = nestest,
        moviePath = moviePath,
        pngPath = dir.resolve("out.png"),
        frameLimit = null,
        expectState = expectState,
        expectFrame = expectFrame,
        verifyChecksum = true,
    )

    @Test
    fun `record mode is deterministic across runs`(@TempDir dir: Path) {
        val movie = writeMovie(dir, 30)
        val a = ReplayCommand.run(options(dir, movie), StringBuilder())
        val b = ReplayCommand.run(options(dir, movie), StringBuilder())

        assertThat(a.exitCode, equalTo(0))
        assertThat(a.matched, equalTo<Boolean?>(null))
        assertThat(a.frames, equalTo(30))
        assertThat(a.stateHash, equalTo(b.stateHash))
        assertThat(a.frameHash, equalTo(b.frameHash))
    }

    @Test
    fun `a PNG artefact is written for eyeballing`(@TempDir dir: Path) {
        val movie = writeMovie(dir, 10)
        val r = ReplayCommand.run(options(dir, movie), StringBuilder())
        assertThat(Files.exists(r.pngPath), equalTo(true))
    }

    @Test
    fun `verify mode exits 0 when the expected hashes match`(@TempDir dir: Path) {
        val movie = writeMovie(dir, 20)
        val recorded = ReplayCommand.run(options(dir, movie), StringBuilder())

        val verify = ReplayCommand.run(
            options(dir, movie, expectState = recorded.stateHash, expectFrame = recorded.frameHash),
            StringBuilder(),
        )
        assertThat(verify.exitCode, equalTo(0))
        assertThat(verify.matched, equalTo<Boolean?>(true))
    }

    @Test
    fun `verify mode exits 1 and names the mismatch on a wrong hash`(@TempDir dir: Path) {
        val movie = writeMovie(dir, 20)
        val out = StringBuilder()
        val verify = ReplayCommand.run(options(dir, movie, expectState = "deadbeef"), out)

        assertThat(verify.exitCode, equalTo(1))
        assertThat(verify.matched, equalTo<Boolean?>(false))
        assertThat(out.toString(), containsSubstring("state"))
    }

    @Test
    fun `frame limit captures a mid-movie frame`(@TempDir dir: Path) {
        val movie = writeMovie(dir, 60)
        val full = ReplayCommand.run(options(dir, movie), StringBuilder())
        val early = ReplayCommand.run(
            options(dir, movie).copy(frameLimit = 10),
            StringBuilder(),
        )
        assertThat(early.frames, equalTo(10))
        assertThat(early.stateHash != full.stateHash, equalTo(true))
    }

    @Test
    fun `an emulator throw becomes a clean EXIT_ERROR, not a stack trace`(@TempDir dir: Path) {
        val rom = ByteArray(16 + 16384).apply {
            this[0] = 'N'.code.toByte(); this[1] = 'E'.code.toByte()
            this[2] = 'S'.code.toByte(); this[3] = 0x1A
            this[4] = 1
            this[5] = 0
            this[6] = 0xE0.toByte()
            this[7] = 0xE0.toByte()
        }
        val romPath = dir.resolve("unsupported.nes")
        Files.write(romPath, rom)
        val movie = writeMovie(dir, 1)

        val out = StringBuilder()
        val r = ReplayCommand.run(
            options(dir, movie).copy(romPath = romPath),
            out,
        )
        assertThat(r.exitCode, equalTo(3))
        assertThat(out.toString(), containsSubstring("emulator threw"))
    }

    @Test
    fun `a wrong ROM checksum fails fast before replaying`(@TempDir dir: Path) {
        val movie = writeMovie(dir, 5, checksum = "base64:AAAAAAAAAAAAAAAAAAAAAA==")
        val out = StringBuilder()
        val r = ReplayCommand.run(options(dir, movie), out)

        assertThat(r.exitCode, equalTo(2))
        assertThat(out.toString(), containsSubstring("checksum"))
    }
}
