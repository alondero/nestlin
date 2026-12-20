package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin

class MovieLiveRecorder(
    private val nestlin: Nestlin,
    private val romFilename: String,
    private val romChecksum: String,
    private val palFlag: Boolean = false,
) {
    private val inputs = mutableListOf<MovieInput>()

    val frameCount: Int get() = inputs.size

    private val latchHook: () -> Unit = {
        inputs.add(
            MovieInput(
                controller1 = nestlin.getController1().buttons,
                controller2 = nestlin.getController2().buttons,
                controller3 = nestlin.getController3().buttons,
                controller4 = nestlin.getController4().buttons,
            )
        )
        nestlin.getController1().commitPendingToButtons()
        nestlin.getController2().commitPendingToButtons()
        nestlin.getController3().commitPendingToButtons()
        nestlin.getController4().commitPendingToButtons()
    }

    fun start() {
        nestlin.ppu.addFrameCompletionListener(latchHook)
    }

    fun stopAndSnapshot(): Movie {
        nestlin.ppu.removeFrameCompletionListener(latchHook)
        return Movie(
            romFilename = romFilename,
            romChecksum = romChecksum,
            palFlag = palFlag,
            fourscore = nestlin.memory.usesFourScore(),
            inputs = inputs.toList(),
        )
    }

    fun cancel() {
        nestlin.ppu.removeFrameCompletionListener(latchHook)
        inputs.clear()
    }
}
