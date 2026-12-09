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
        nestlin.powerReset()
        replayInto(nestlin, movie)
        return nestlin
    }

    fun replayInto(nestlin: Nestlin, movie: Movie) {
        for (input in movie.inputs) {
            input.applyCommands(nestlin)
            nestlin.getController1().setButtonBitmap(input.controller1)
            nestlin.getController2().setButtonBitmap(input.controller2)
            nestlin.runOneFrame()
        }
    }
}
