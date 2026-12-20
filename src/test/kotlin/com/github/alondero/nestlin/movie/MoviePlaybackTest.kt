package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.testutil.spinLoopRom
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MoviePlaybackTest {
    @Test
    fun `movie device validation rejects unsupported codes before playback setup`() {
        val movie = Movie(
            romFilename = "game",
            romChecksum = "base64:x",
            port0 = 99,
            inputs = listOf(MovieInput(controller1 = 0)),
        )

        val error = assertThrows(IllegalArgumentException::class.java) {
            validateMovieInputDevices(movie)
        }

        assertTrue(error.message!!.contains("Unsupported FM2 port device code 99"), error.message)
    }

    @Test
    fun `movie playback validation rejects a malformed base64 savestate header`() {
        val movie = Movie(
            romFilename = "game",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = 0)),
            savestateBase64 = "not valid base64!",
        )

        val error = assertThrows(IllegalArgumentException::class.java) {
            validateMoviePlayback(movie)
        }

        assertTrue(error.message!!.contains("not valid Base64"), error.message)
    }


    @Test
    fun `movie playback validation rejects an anchor made on a different ROM`() {
        val anchorNestlin = Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
        }
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = 0)),
            savestateBase64 = MovieAnchor.capture(anchorNestlin),
        )
        val otherNestlin = Nestlin().apply {
            loadBytes(spinLoopRom())
            powerReset()
        }

        val error = assertThrows(SaveState.IncompatibleSaveStateException::class.java) {
            validateMoviePlayback(movie, otherNestlin)
        }

        assertTrue(error.message!!.contains("ROM mismatch"), error.message)
    }

    @Test
    fun `zapper off-screen shot suppresses light even over a bright pixel`() {
        val offScreenShot = MovieZapperInput(x = 10, y = 20, button = 2, bogo = 5)
        val normalShot = MovieZapperInput(x = 10, y = 20, button = 1, bogo = 5)

        assertFalse(zapperLightDetected(brightness = 500, zapper = offScreenShot))
        assertTrue(zapperLightDetected(brightness = 500, zapper = normalShot))
    }


}
