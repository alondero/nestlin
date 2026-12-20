package com.github.alondero.nestlin.movie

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
}
