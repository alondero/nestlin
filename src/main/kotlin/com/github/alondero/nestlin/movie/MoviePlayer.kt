package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.file.load
import java.nio.file.Path

class MoviePlayer {

    fun replay(romPath: Path, movie: Movie, verifyChecksum: Boolean = true): Nestlin {
        if (verifyChecksum && movie.romChecksum.isNotEmpty()) {
            val image = romPath.load() ?: error("Could not load ROM: $romPath")
            val actual = Fm2Format.romChecksum(image)
            require(actual == movie.romChecksum) {
                "ROM checksum mismatch: movie expects ${movie.romChecksum}, but $romPath hashes to $actual"
            }
        }
        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(romPath)
        }
        if (movie.savestateBase64.isNullOrEmpty()) {
            nestlin.powerReset()
        }
        replayInto(nestlin, movie)
        return nestlin
    }

    fun replayInto(nestlin: Nestlin, movie: Movie) {
        loadMovieAnchorIfPresent(nestlin, movie)
        configureMovieInputDevices(nestlin, movie)
        for (input in movie.inputs) {
            input.applyCommands(nestlin)
            input.applyInputState(nestlin)
            nestlin.runOneFrame()
        }
    }
}
