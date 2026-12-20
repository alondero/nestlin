package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.ZAPPER_BRIGHTNESS_THRESHOLD
import java.io.ByteArrayInputStream

internal fun validateMoviePlayback(movie: Movie, nestlin: Nestlin? = null) {
    validateMovieInputDevices(movie)
    val anchor = MovieAnchor.decode(movie)
    if (anchor != null && nestlin != null) {
        SaveState.validateHeader(nestlin, ByteArrayInputStream(anchor))
    }
}

internal fun loadMovieAnchorIfPresent(nestlin: Nestlin, movie: Movie): Boolean {
    val anchor = MovieAnchor.decode(movie) ?: return false
    nestlin.initialiseCartridgeForSaveStateLoad()
    nestlin.loadState(ByteArrayInputStream(anchor))
    return true
}

internal fun validateMovieInputDevices(movie: Movie) {
    validateMoviePort(movie.port0)
    validateMoviePort(movie.port1)
    if (movie.port2 != Movie.PORT_NONE) {
        throw IllegalArgumentException("Unsupported FM2 expansion device code ${movie.port2}")
    }
}

internal fun configureMovieInputDevices(nestlin: Nestlin, movie: Movie): Memory.InputConfiguration {
    validateMovieInputDevices(movie)
    val previous = nestlin.memory.snapshotInputConfiguration()
    if (movie.fourscore) {
        nestlin.memory.useFourScore()
    } else {
        configureMoviePort(nestlin.memory, 0, movie.port0)
        configureMoviePort(nestlin.memory, 1, movie.port1)
    }
    return previous
}

private fun validateMoviePort(portType: Int) {
    if (portType != Movie.PORT_NONE && portType != Movie.PORT_GAMEPAD && portType != Movie.PORT_ZAPPER) {
        throw IllegalArgumentException("Unsupported FM2 port device code $portType")
    }
}

private fun configureMoviePort(memory: Memory, index: Int, portType: Int) {
    when (portType) {
        Movie.PORT_NONE -> memory.useNoDevice(index)
        Movie.PORT_GAMEPAD -> memory.useStandardGamepad(index)
        Movie.PORT_ZAPPER -> memory.useZapper(index)
        else -> throw IllegalArgumentException("Unsupported FM2 port device code $portType")
    }
}

internal fun MovieInput.applyInputState(nestlin: Nestlin) {
    nestlin.getController1().setButtonBitmap(controller1)
    nestlin.getController2().setButtonBitmap(controller2)
    nestlin.getController3().setButtonBitmap(controller3)
    nestlin.getController4().setButtonBitmap(controller4)

    val zapper = zapper2 ?: zapper1
    if (zapper == null) {
        nestlin.memory.clearZapperInputOverride()
    } else {
        val lightSnapshot = zapperLightDetected(nestlin, zapper)
        nestlin.memory.setZapperInputOverride(
            trigger = { zapper.bogo != 0 },
            light = { zapperLightDetected(nestlin, zapper) },
            lightSnapshot = { lightSnapshot },
        )
    }
}

private fun zapperLightDetected(nestlin: Nestlin, zapper: MovieZapperInput): Boolean =
    zapperLightDetected(nestlin.ppu.aimBrightness(zapper.x, zapper.y), zapper)

internal fun zapperLightDetected(brightness: Int, zapper: MovieZapperInput): Boolean =
    (zapper.button and 2) == 0 && brightness > ZAPPER_BRIGHTNESS_THRESHOLD
