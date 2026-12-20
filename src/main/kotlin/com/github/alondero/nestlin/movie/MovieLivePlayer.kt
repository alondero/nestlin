package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.Nestlin

class MovieLivePlayer(
    private val nestlin: Nestlin,
    private val movie: Movie,
    private val serviceReset: (() -> Unit)? = null,
) {
    private var nextRow: Int = 0

    private var previousInputConfiguration: Memory.InputConfiguration? = null
    private var previousBatteryRam: Memory.BatteryRamSnapshot? = null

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
            row.applyInputState(nestlin)
            nextRow++
        }
    }

    fun start() {
        if (previousInputConfiguration == null) {
            previousBatteryRam = nestlin.memory.snapshotBatteryRam()
        }
        loadMovieAnchorIfPresent(nestlin, movie)
        if (previousInputConfiguration == null) {
            previousInputConfiguration = configureMovieInputDevices(nestlin, movie)
        }
        nextRow = 0
        nestlin.ppu.addFrameCompletionListener(latchHook)
        val row0 = movie.inputs.firstOrNull()
        if (row0 != null) {
            row0.applyCommands(nestlin, serviceReset ?: {})
            row0.applyInputState(nestlin)
            nextRow = 1
        }
    }

    fun stop() {
        nestlin.ppu.removeFrameCompletionListener(latchHook)
        previousInputConfiguration?.let { nestlin.memory.restoreInputConfiguration(it) }
        previousInputConfiguration = null
        previousBatteryRam?.let { nestlin.memory.restoreBatteryRam(it) }
        previousBatteryRam = null
        nestlin.clearRewindHistory()
    }
}
