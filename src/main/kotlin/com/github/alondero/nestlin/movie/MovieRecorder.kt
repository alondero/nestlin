package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin

class MovieRecorder(
    private val romFilename: String,
    private val romChecksum: String,
    private val palFlag: Boolean = false,
) {
    private val inputs = mutableListOf<MovieInput>()
    private var fourscore = false

    val frameCount: Int get() = inputs.size

    fun captureFrame(nestlin: Nestlin) {
        fourscore = nestlin.memory.usesFourScore()
        inputs.add(
            MovieInput(
                controller1 = nestlin.getController1().buttons,
                controller2 = nestlin.getController2().buttons,
                controller3 = nestlin.getController3().buttons,
                controller4 = nestlin.getController4().buttons,
            )
        )
    }

    fun toMovie(): Movie =
        Movie(
            romFilename = romFilename,
            romChecksum = romChecksum,
            palFlag = palFlag,
            fourscore = fourscore,
            inputs = inputs.toList(),
        )
}
