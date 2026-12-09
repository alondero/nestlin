package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin

class MovieLivePlayer(
    private val nestlin: Nestlin,
    private val movie: Movie,
    private val serviceReset: (() -> Unit)? = null,
) {
    private var nextRow: Int = 0

    private var framesDriven: Int = 0

    val isFinished: Boolean get() = framesDriven >= movie.length
    val currentRow: Int get() = (nextRow - 1).coerceAtLeast(0)
    val framesDrivenCount: Int get() = framesDriven
    val totalFrames: Int get() = movie.length

    private val latchHook: () -> Unit = {
        framesDriven++
        if (nextRow < movie.length) {
            val row = movie.inputs[nextRow]
            row.applyCommands(nestlin, serviceReset ?: {})
            nestlin.getController1().setButtonBitmap(row.controller1)
            nestlin.getController2().setButtonBitmap(row.controller2)
            nextRow++
        }
    }

    fun start() {
        nextRow = 0
        nestlin.ppu.addFrameCompletionListener(latchHook)
        val row0 = movie.inputs.firstOrNull()
        if (row0 != null) {
            row0.applyCommands(nestlin, serviceReset ?: {})
            nestlin.getController1().setButtonBitmap(row0.controller1)
            nestlin.getController2().setButtonBitmap(row0.controller2)
            nextRow = 1
        }
    }

    fun stop() {
        nestlin.ppu.removeFrameCompletionListener(latchHook)
    }
}
