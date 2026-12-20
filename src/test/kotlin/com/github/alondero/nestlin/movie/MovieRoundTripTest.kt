package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Controller.Button
import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.file.load
import com.github.alondero.nestlin.testutil.TestRoms
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream

class MovieRoundTripTest {

    private val romPath = TestRoms.nestestPath()

    private fun scriptedInput(frame: Int): MovieInput {
        val c1 = when (frame % 4) {
            0 -> 0
            1 -> Button.A.mask
            2 -> Button.A.mask or Button.RIGHT.mask
            else -> Button.START.mask
        }
        return MovieInput(controller1 = c1)
    }

    private fun snapshot(nes: Nestlin): ByteArray =
        ByteArrayOutputStream().also { nes.saveState(it) }.toByteArray()

    private fun buildInes(
        prgBanks: Int = 1,
        chrBanks: Int = 1,
        trainerPresent: Boolean = false,
        mapper: Int = 0,
        prgFill: Byte = 0xAA.toByte(),
        chrFill: Byte = 0xBB.toByte(),
        trainerFill: Byte = 0xCC.toByte(),
    ): ByteArray {
        val header = ByteArray(16)
        header[0] = 0x4E.toByte(); header[1] = 0x45.toByte()
        header[2] = 0x53.toByte(); header[3] = 0x1A.toByte()
        header[4] = prgBanks.toByte()
        header[5] = chrBanks.toByte()
        val byte6 = (mapper and 0x0F) or (if (trainerPresent) 0x04 else 0x00)
        header[6] = byte6.toByte()
        val byte7 = mapper and 0xF0
        header[7] = byte7.toByte()

        val trainer = if (trainerPresent) ByteArray(512) { trainerFill } else ByteArray(0)
        val prg = ByteArray(prgBanks * 16384) { prgFill }
        val chr = ByteArray(chrBanks * 8192) { chrFill }
        return header + trainer + prg + chr
    }


    @Test
    fun `romChecksum skips the 512-byte trainer when the trainer bit is set`() {
        val withTrainer = buildInes(trainerPresent = true, trainerFill = 0xFF.toByte())
        val withoutTrainer = buildInes(trainerPresent = false)

        assertEquals(
            Fm2Format.romChecksum(withoutTrainer),
            Fm2Format.romChecksum(withTrainer),
            "Trainer bytes (0xFF) must not contribute to the checksum when byte 6 bit 2 is set",
        )
    }

    @Test
    fun `romChecksum includes trainer bytes when the trainer bit is clear`() {
        val withTrainerSkipped = buildInes(trainerPresent = true)

        val bodySource = buildInes(trainerPresent = false)
        val header = bodySource.copyOfRange(0, 16).also {
            it[6] = 0x00
        }
        val trainer = ByteArray(512) { 0xFF.toByte() }
        val body = bodySource.copyOfRange(16, bodySource.size)
        val spliced = header + trainer + body

        assertNotEquals(
            Fm2Format.romChecksum(spliced),
            Fm2Format.romChecksum(withTrainerSkipped),
            "When the trainer bit is clear, the trainer must be hashed as part of the body " +
                "(so the checksum must DIFFER from the trainer-skipped case)",
        )
    }

    @Test
    fun `romChecksum excludes the iNES header (mapper and submapper bits do not affect the hash)`() {
        val mapper0 = buildInes(mapper = 0, prgFill = 0x42.toByte(), chrFill = 0x33.toByte())
        val mapper16 = buildInes(mapper = 16, prgFill = 0x42.toByte(), chrFill = 0x33.toByte())

        assertEquals(
            Fm2Format.romChecksum(mapper0),
            Fm2Format.romChecksum(mapper16),
            "Mapper number lives in the header, which must be excluded from the hash",
        )
    }

    @Test
    fun `romChecksum handles CHR-RAM ROMs (chrBanks=0) as MD5 of PRG only`() {
        val prgFill: Byte = 0x55.toByte()
        val rom = buildInes(prgBanks = 2, chrBanks = 0, prgFill = prgFill, chrFill = 0x00)
        val prgOnly = ByteArray(2 * 16384) { prgFill }
        val expectedDigest = java.security.MessageDigest.getInstance("MD5").digest(prgOnly)
        val expected = "base64:" + java.util.Base64.getEncoder().encodeToString(expectedDigest)

        assertEquals(
            expected,
            Fm2Format.romChecksum(rom),
            "CHR-RAM ROMs (chrBanks=0) must hash PRG only, matching MD5(PRG_bytes)",
        )
    }

    @Test
    fun `fm2 pad columns follow the RLDUTSBA mnemonic`() {
        val movie = Movie(
            "nestest", "base64:x", inputs = listOf(
                MovieInput(controller1 = Button.A.mask),
                MovieInput(controller1 = Button.RIGHT.mask),
                MovieInput(controller1 = Button.START.mask or Button.B.mask),
            )
        )
        val text = Fm2Format.write(movie)

        assertTrue(text.contains("|0|.......A|........||"), "A is the rightmost pad column\n$text")
        assertTrue(text.contains("|0|R.......|........||"), "Right is the leftmost pad column\n$text")
        assertTrue(text.contains("|0|....T.B.|........||"), "Start renders as T (col 4) and B as B (col 6)\n$text")
    }


    @Test
    fun `fm2 fourscore rows write and read all four gamepads`() {
        val input = MovieInput(
            controller1 = Button.A.mask,
            controller2 = Button.B.mask,
            controller3 = Button.START.mask,
            controller4 = Button.RIGHT.mask,
        )
        val movie = Movie(
            romFilename = "fourscore-game",
            romChecksum = "base64:abc==",
            fourscore = true,
            inputs = listOf(input),
        )

        val text = Fm2Format.write(movie)

        assertTrue(
            text.contains("|0|.......A|......B.|....T...|R.......||"),
            "fourscore rows must use the FCEUX four-pad layout\n$text",
        )
        assertEquals(movie, Fm2Format.read(text))
    }

    @Test
    fun `fm2 zapper fields write and read without becoming gamepad bits`() {
        val input = MovieInput(
            controller1 = Button.A.mask,
            zapper2 = MovieZapperInput(x = 12, y = 34, button = 1, bogo = 5, zapHit = -1),
        )
        val movie = Movie(
            romFilename = "zapper-game",
            romChecksum = "base64:abc==",
            port1 = Movie.PORT_ZAPPER,
            inputs = listOf(input),
        )

        val text = Fm2Format.write(movie)

        assertTrue(text.contains("|0|.......A|012 034 1 5 18446744073709551615||"), "zapper field layout\n$text")
        assertEquals(movie, Fm2Format.read(text))
    }

    @Test
    fun `fm2 savestate header writes and reads a base64 anchor`() {
        val movie = Movie(
            romFilename = "anchored-game",
            romChecksum = "base64:abc==",
            savestateBase64 = "QUJD",
            inputs = listOf(MovieInput(controller1 = Button.A.mask)),
        )

        val text = Fm2Format.write(movie)

        assertTrue(text.contains("savestate QUJD\n"), text)
        assertEquals(movie, Fm2Format.read(text))
    }

    @Test
    fun `recording from a captured savestate replays byte-identical final state`() {
        val warmupFrames = 30
        val frames = 60
        val checksum = Fm2Format.romChecksum(romPath.load()!!)

        val direct = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(romPath)
        }
        direct.powerReset()
        repeat(warmupFrames) { frame ->
            direct.getController1().setButtonBitmap(scriptedInput(frame).controller1)
            direct.runOneFrame()
        }

        val recorder = MovieRecorder(romFilename = "nestest", romChecksum = checksum)
        recorder.captureAnchor(direct)
        repeat(frames) { frame ->
            val input = scriptedInput(frame)
            direct.getController1().setButtonBitmap(input.controller1)
            direct.getController2().setButtonBitmap(input.controller2)
            direct.runOneFrame()
            recorder.captureFrame(direct)
        }
        val expected = snapshot(direct)

        val movie = Fm2Format.read(Fm2Format.write(recorder.toMovie()))
        val replayed = MoviePlayer().replay(romPath, movie)
        val actual = snapshot(replayed)

        assertArrayEquals(
            expected, actual,
            "Replaying a savestate-anchored FM2 movie must reproduce the original run byte-for-byte",
        )
    }

    @Test
    fun `movie survives an fm2 write then read round-trip`() {
        val original = Movie(
            romFilename = "nestest",
            romChecksum = "base64:abc==",
            palFlag = true,
            rerecordCount = 7,
            inputs = (0 until 30).map { scriptedInput(it) },
        )

        val parsed = Fm2Format.read(Fm2Format.write(original))

        assertEquals(original.romFilename, parsed.romFilename, "romFilename")
        assertEquals(original.romChecksum, parsed.romChecksum, "romChecksum")
        assertEquals(original.palFlag, parsed.palFlag, "palFlag")
        assertEquals(original.rerecordCount, parsed.rerecordCount, "rerecordCount")
        assertEquals(original.inputs, parsed.inputs, "input log must round-trip exactly")
    }


    @Test
    fun `recorder emits the fourscore variant when the adapter is connected`() {
        val nes = Nestlin()
        nes.memory.useFourScore()
        nes.getController3().setButtonBitmap(Button.START.mask)
        nes.getController4().setButtonBitmap(Button.RIGHT.mask)
        val recorder = MovieRecorder(romFilename = "fourscore-game", romChecksum = "base64:x")

        recorder.captureFrame(nes)
        val movie = recorder.toMovie()
        val text = Fm2Format.write(movie)

        assertTrue(movie.fourscore, "recorder must mark the movie as fourscore")
        assertTrue(text.contains("|0|........|........|....T...|R.......||"), text)
        assertEquals(movie, Fm2Format.read(text))
    }

    @Test
    fun `recording then replaying reproduces byte-identical final state`() {
        val frames = 90
        val checksum = Fm2Format.romChecksum(romPath.load()!!)

        val direct = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(romPath)
        }
        direct.powerReset()
        val recorder = MovieRecorder(romFilename = "nestest", romChecksum = checksum)
        repeat(frames) { frame ->
            val input = scriptedInput(frame)
            direct.getController1().setButtonBitmap(input.controller1)
            direct.getController2().setButtonBitmap(input.controller2)
            direct.runOneFrame()
            recorder.captureFrame(direct)
        }
        val expected = snapshot(direct)

        val movie = Fm2Format.read(Fm2Format.write(recorder.toMovie()))
        assertEquals(frames, movie.length, "every frame should have produced one input row")

        val replayed = MoviePlayer().replay(romPath, movie)
        val actual = snapshot(replayed)

        assertArrayEquals(
            expected, actual,
            "Replaying the recorded FM2 movie must reproduce the original run byte-for-byte",
        )
    }

    @Test
    fun `replay rejects a movie whose checksum does not match the ROM`() {
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:deadbeefdeadbeefdeadbe==",
            inputs = listOf(MovieInput(controller1 = 0)),
        )
        try {
            MoviePlayer().replay(romPath, movie)
            org.junit.jupiter.api.Assertions.fail("Expected a checksum-mismatch failure")
        } catch (e: IllegalArgumentException) {
            assertTrue(
                e.message?.contains("checksum mismatch") == true,
                "Expected a checksum-mismatch message, got: ${e.message}",
            )
        }
    }
}
