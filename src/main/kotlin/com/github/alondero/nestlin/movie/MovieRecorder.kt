package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin

class MovieRecorder(
    private val romFilename: String,
    private val romChecksum: String,
    private val palFlag: Boolean = false,
) {
    private val inputs = mutableListOf<MovieInput>()

    val frameCount: Int get() = inputs.size

    fun captureFrame(nestlin: Nestlin) {
        inputs.add(
            MovieInput(
                controller1 = nestlin.getController1().buttons,
                controller2 = nestlin.getController2().buttons,
            )
        )
    }

    fun toMovie(): Movie =
        Movie(romFilename = romFilename, romChecksum = romChecksum, palFlag = palFlag, inputs = inputs.toList())
}
