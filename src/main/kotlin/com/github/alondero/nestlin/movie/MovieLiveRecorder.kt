package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin

class MovieLiveRecorder(
    private val nestlin: Nestlin,
    private val romFilename: String,
    private val romChecksum: String,
    private val palFlag: Boolean = false,
) {
    private val inputs = mutableListOf<MovieInput>()
    private var savestateBase64: String? = null

    val frameCount: Int get() = inputs.size

    fun captureAnchor() {
        require(inputs.isEmpty()) { "Capture the savestate anchor before recording input frames" }
        savestateBase64 = MovieAnchor.capture(nestlin)
    }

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
            savestateBase64 = savestateBase64,
        )
    }

    fun cancel() {
        nestlin.ppu.removeFrameCompletionListener(latchHook)
        inputs.clear()
    }
}
