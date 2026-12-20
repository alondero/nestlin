package com.github.alondero.nestlin.movie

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
    fun `zapper off-screen shot suppresses light even over a bright pixel`() {
        val offScreenShot = MovieZapperInput(x = 10, y = 20, button = 2, bogo = 5)
        val normalShot = MovieZapperInput(x = 10, y = 20, button = 1, bogo = 5)

        assertFalse(zapperLightDetected(brightness = 500, zapper = offScreenShot))
        assertTrue(zapperLightDetected(brightness = 500, zapper = normalShot))
    }


}
