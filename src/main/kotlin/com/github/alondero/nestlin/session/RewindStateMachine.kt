package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.rewind.RewindBuffer
import java.io.OutputStream

class RewindStateMachine(
    private val buffer: RewindBuffer,
    private val saveState: (OutputStream) -> Unit,
    private val loadState: (ByteArray, Int) -> Unit,
    private val renderOneFrame: () -> Unit,
    private val setMuted: (Boolean) -> Unit,
    private val paceFrame: () -> Unit,
    private val park: () -> Unit,
    private val isGameLoaded: () -> Boolean,
    private val isEnabled: () -> Boolean,
) {

    enum class State { IDLE, SCRUBBING, WAS_REWINDING }
    enum class TickAction { STEP_NORMAL, STEP_REWIND, NOOP }

    @Volatile
    private var rewindActive = false

    @Volatile
    var state: State = State.IDLE
        private set

    fun isRewinding(): Boolean = state == State.SCRUBBING

    var framesPerStep: Int = 3

    private var suppressCapture = false

    fun setRewindActive(active: Boolean) {
        rewindActive = active
    }

    fun tick(): TickAction {
        val wantScrub = rewindActive && isEnabled() && isGameLoaded()
        return when {
            wantScrub && state == State.IDLE -> {
                enterScrub()
                tick()
            }
            !wantScrub && state == State.SCRUBBING -> {
                exitScrub()
                TickAction.STEP_NORMAL
            }
            wantScrub && state == State.SCRUBBING -> {
                stepScrub()
                TickAction.STEP_REWIND
            }
            state == State.WAS_REWINDING -> {
                state = State.IDLE
                TickAction.STEP_NORMAL
            }
            else -> TickAction.STEP_NORMAL
        }
    }

    private fun enterScrub() {
        state = State.SCRUBBING
        setMuted(true)
    }

    private fun exitScrub() {
        state = State.WAS_REWINDING
        setMuted(false)
    }

    private fun stepScrub() {
        val snapshot = buffer.rewindSnapshot(framesPerStep)
        if (snapshot == null) {
            park()
            return
        }
        suppressCapture = true
        try {
            loadState(snapshot.bytes, snapshot.length)
            renderOneFrame()
        } finally {
            suppressCapture = false
        }
        paceFrame()
    }

    fun captureFrame(onCaptureFailure: (Throwable) -> Unit) {
        if (!isEnabled()) return
        if (suppressCapture) return
        if (!isGameLoaded()) return
        try {
            buffer.captureSerialized(saveState)
        } catch (t: Throwable) {
            onCaptureFailure(t)
        }
    }

    fun clearBuffer() {
        buffer.clear()
    }
}
