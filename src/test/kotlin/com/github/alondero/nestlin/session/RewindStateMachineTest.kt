package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.rewind.RewindBuffer
import com.github.alondero.nestlin.testutil.failTest
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

class RewindStateMachineTest {

    private class Harness(
        initialBuffer: List<ByteArray> = emptyList(),
        val gameLoaded: Boolean = true,
        val enabled: Boolean = true,
    ) {
        val buffer = RewindBuffer(16).also { initialBuffer.forEach { b -> it.capture(b) } }
        var saveCount = 0
        var loadCount = 0
        var renderCount = 0
        var paceCount = 0
        var parkCount = 0
        var muted: Boolean? = null

        val machine = RewindStateMachine(
            buffer = buffer,
            saveState = { out -> saveCount++; out.write(byteArrayOf(saveCount.toByte())) },
            loadState = { _, _ -> loadCount++ },
            renderOneFrame = { renderCount++ },
            setMuted = { muted = it },
            paceFrame = { paceCount++ },
            park = { parkCount++ },
            isGameLoaded = { gameLoaded },
            isEnabled = { enabled },
        )
    }

    @Test
    fun `IDLE stays IDLE when no rewind requested`() {
        val h = Harness()
        assertThat(h.machine.tick(), equalTo(RewindStateMachine.TickAction.STEP_NORMAL))
        assertThat(h.machine.state, equalTo(RewindStateMachine.State.IDLE))
        assertFalse(h.machine.isRewinding())
        assertThat(h.saveCount, equalTo(0))
        assertThat(h.loadCount, equalTo(0))
    }

    @Test
    fun `IDLE + rewindActive transitions to SCRUBBING and mutes audio`() {
        val h = Harness()
        h.machine.setRewindActive(true)
        assertThat(h.machine.tick(), equalTo(RewindStateMachine.TickAction.STEP_REWIND))
        assertThat(h.machine.state, equalTo(RewindStateMachine.State.SCRUBBING))
        assertTrue(h.machine.isRewinding())
        assertThat(h.muted, equalTo(true))
    }

    @Test
    fun `SCRUBBING unloads, renders, and paces each tick`() {
        val h = Harness(initialBuffer = listOf(byteArrayOf(1), byteArrayOf(2), byteArrayOf(3)))
        h.machine.setRewindActive(true)
        h.machine.tick()
        assertThat(h.machine.state, equalTo(RewindStateMachine.State.SCRUBBING))
        assertThat(h.loadCount, equalTo(1))
        assertThat(h.renderCount, equalTo(1))
        assertThat(h.paceCount, equalTo(1))
        h.machine.tick()
        assertThat(h.loadCount, equalTo(2))
        assertThat(h.paceCount, equalTo(2))
    }

    @Test
    fun `SCRUBBING parks when buffer is empty instead of loading`() {
        val h = Harness(initialBuffer = emptyList())
        h.machine.setRewindActive(true)
        h.machine.tick()
        assertThat(h.machine.state, equalTo(RewindStateMachine.State.SCRUBBING))
        assertThat(h.loadCount, equalTo(0))
        assertThat(h.renderCount, equalTo(0))
        assertThat(h.parkCount, equalTo(1))
        h.machine.tick()
        assertThat(h.parkCount, equalTo(2))
    }

    @Test
    fun `SCRUBBING + rewind released transitions through WAS_REWINDING then IDLE`() {
        val h = Harness(initialBuffer = listOf(byteArrayOf(1), byteArrayOf(2)))
        h.machine.setRewindActive(true)
        h.machine.tick()
        h.machine.setRewindActive(false)
        assertThat(h.machine.tick(), equalTo(RewindStateMachine.TickAction.STEP_NORMAL))
        assertThat(h.machine.state, equalTo(RewindStateMachine.State.WAS_REWINDING))
        assertThat(h.muted, equalTo(false))
        assertFalse(h.machine.isRewinding())
        h.muted = null
        assertThat(h.machine.tick(), equalTo(RewindStateMachine.TickAction.STEP_NORMAL))
        assertThat(h.machine.state, equalTo(RewindStateMachine.State.IDLE))
        assertThat(h.muted, equalTo(null))
    }

    @Test
    fun `scrubbing a no-game session falls through to IDLE (no scrub)`() {
        val h = Harness(gameLoaded = false)
        h.machine.setRewindActive(true)
        assertThat(h.machine.tick(), equalTo(RewindStateMachine.TickAction.STEP_NORMAL))
        assertThat(h.machine.state, equalTo(RewindStateMachine.State.IDLE))
        assertThat(h.muted, equalTo(null))
    }

    @Test
    fun `scrubbing a disabled session falls through to IDLE (no scrub)`() {
        val h = Harness(enabled = false)
        h.machine.setRewindActive(true)
        assertThat(h.machine.tick(), equalTo(RewindStateMachine.TickAction.STEP_NORMAL))
        assertThat(h.machine.state, equalTo(RewindStateMachine.State.IDLE))
    }

    @Test
    fun `captureFrame no-ops when disabled`() {
        val h = Harness(enabled = false)
        h.machine.captureFrame { failTest("should not be called") }
        assertThat(h.saveCount, equalTo(0))
        assertThat(h.buffer.size, equalTo(0))
    }

    @Test
    fun `captureFrame no-ops when no game loaded`() {
        val h = Harness(gameLoaded = false)
        h.machine.captureFrame { failTest("should not be called") }
        assertThat(h.saveCount, equalTo(0))
        assertThat(h.buffer.size, equalTo(0))
    }

    @Test
    fun `captureFrame appends to the buffer on every successful frame`() {
        val h = Harness()
        h.machine.captureFrame { failTest("should not be called") }
        h.machine.captureFrame { failTest("should not be called") }
        h.machine.captureFrame { failTest("should not be called") }
        assertThat(h.saveCount, equalTo(3))
        assertThat(h.buffer.size, equalTo(3))
    }

    @Test
    fun `captureFrame failure routes to onCaptureFailure and does not crash`() {
        val h = Harness()
        val machine = RewindStateMachine(
            buffer = h.buffer,
            saveState = { throw IllegalStateException("simulated mapper save failure") },
            loadState = { _, _ -> h.loadCount++ },
            renderOneFrame = { h.renderCount++ },
            setMuted = { h.muted = it },
            paceFrame = { h.paceCount++ },
            park = { h.parkCount++ },
            isGameLoaded = { h.gameLoaded },
            isEnabled = { h.enabled },
        )
        var seen: Throwable? = null
        machine.captureFrame { seen = it }
        assertThat(seen?.message, equalTo("simulated mapper save failure"))
        assertThat(h.buffer.size, equalTo(0))
    }

    @Test
    fun `clearBuffer drops every snapshot`() {
        val h = Harness()
        repeat(5) { h.machine.captureFrame { failTest("should not be called") } }
        assertThat(h.buffer.size, equalTo(5))
        h.machine.clearBuffer()
        assertThat(h.buffer.size, equalTo(0))
    }
}
