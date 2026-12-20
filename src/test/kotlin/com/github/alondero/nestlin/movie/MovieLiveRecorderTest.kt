package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Controller
import com.github.alondero.nestlin.Controller.Button
import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.file.load
import com.github.alondero.nestlin.testutil.TestRoms
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MovieLiveRecorderTest {

    private val romPath by lazy { TestRoms.nestestPath() }

    private fun freshNestlin(): Nestlin =
        Nestlin().apply {
            config.speedThrottlingEnabled = false
            loadBytes(TestRoms.nestestBytes())
        }.also { it.powerReset() }

    @Test
    fun `captured row matches the latched buttons, not mid-frame pending changes`() {
        val nes = freshNestlin()
        nes.getController1().setButtonBitmap(0)
        nes.getController1().pendingButtons = Button.A.mask

        val recorder = MovieLiveRecorder(nes, "nestest", "base64:x")
        recorder.start()

        nes.runOneFrame()
        nes.getController1().pendingButtons = 0

        nes.runOneFrame()

        val movie = recorder.stopAndSnapshot()
        assertEquals(2, movie.length, "two frames should have produced two rows")
        assertEquals(0, movie.inputs[0].controller1, "row 0: pre-latch state — game saw 0 during frame 0")
        assertEquals(Button.A.mask, movie.inputs[1].controller1, "row 1: A was committed at frame-0 latch, game saw A during frame 1")
    }

    @Test
    fun `pending is committed to buttons at the next frame boundary`() {
        val nes = freshNestlin()
        nes.getController1().setButtonBitmap(0)
        nes.getController1().pendingButtons = 0

        val recorder = MovieLiveRecorder(nes, "nestest", "base64:x")
        recorder.start()

        nes.runOneFrame()
        nes.getController1().pendingButtons = Button.A.mask
        nes.runOneFrame()
        nes.runOneFrame()

        val movie = recorder.stopAndSnapshot()
        assertEquals(3, movie.length, "three runOneFrame() calls → three captured rows")
        assertEquals(0, movie.inputs[0].controller1, "row 0: pre-latch state")
        assertEquals(0, movie.inputs[1].controller1, "row 1: A not yet committed — A press happens AFTER frame 0's latch")
        assertEquals(Button.A.mask, movie.inputs[2].controller1, "row 2: A was committed at frame-1 latch, game saw A during frame 2")
    }

    @Test
    fun `cancel detaches the hook and discards the partial capture`() {
        val nes = freshNestlin()
        nes.getController1().setButtonBitmap(0)
        nes.getController1().pendingButtons = Button.A.mask

        val recorder = MovieLiveRecorder(nes, "nestest", "base64:x")
        recorder.start()
        nes.runOneFrame()
        nes.runOneFrame()
        recorder.cancel()

        nes.getController1().pendingButtons = Button.B.mask
        nes.runOneFrame()
        nes.runOneFrame()

        recorder.cancel()
    }

    @Test
    fun `live recording round-trips through headless replay`() {
        val nes = freshNestlin()
        val checksum = Fm2Format.romChecksum(romPath.load()!!)

        val recorder = MovieLiveRecorder(nes, "nestest", checksum)
        recorder.start()

        nes.getController1().pendingButtons = Button.A.mask
        repeat(30) { nes.runOneFrame() }
        nes.getController1().pendingButtons = 0
        repeat(30) { nes.runOneFrame() }
        nes.getController1().pendingButtons = Button.B.mask or Button.RIGHT.mask
        repeat(30) { nes.runOneFrame() }
        nes.getController1().pendingButtons = 0
        repeat(30) { nes.runOneFrame() }

        val liveMovie = recorder.stopAndSnapshot()
        val finalStateLive = java.io.ByteArrayOutputStream().also { nes.saveState(it) }.toByteArray()

        val replayed = MoviePlayer().replay(romPath, Fm2Format.read(Fm2Format.write(liveMovie)), verifyChecksum = false)
        val finalStateReplayed = java.io.ByteArrayOutputStream().also { replayed.saveState(it) }.toByteArray()

        assertEquals(
            liveMovie.length, 120,
            "live recording should have produced 120 input rows (4 × 30 frames)"
        )
        org.junit.jupiter.api.Assertions.assertArrayEquals(
            finalStateLive, finalStateReplayed,
            "live recording must reproduce the same final state when replayed headlessly"
        )
    }


    @Test
    fun `anchored live recording round-trips through headless replay`() {
        val nes = freshNestlin()
        val checksum = Fm2Format.romChecksum(romPath.load()!!)

        repeat(12) { nes.runOneFrame() }
        val recorder = MovieLiveRecorder(nes, "nestest", checksum)
        recorder.captureAnchor()
        recorder.start()

        nes.getController1().pendingButtons = Button.A.mask
        repeat(20) { nes.runOneFrame() }
        nes.getController1().pendingButtons = Button.B.mask or Button.RIGHT.mask
        repeat(20) { nes.runOneFrame() }

        val liveMovie = recorder.stopAndSnapshot()
        val finalStateLive = java.io.ByteArrayOutputStream().also { nes.saveState(it) }.toByteArray()

        val replayed = MoviePlayer().replay(romPath, Fm2Format.read(Fm2Format.write(liveMovie)), verifyChecksum = false)
        val finalStateReplayed = java.io.ByteArrayOutputStream().also { replayed.saveState(it) }.toByteArray()

        assertEquals(40, liveMovie.length, "anchored recording should capture every frame after the anchor")
        org.junit.jupiter.api.Assertions.assertTrue(
            !liveMovie.savestateBase64.isNullOrEmpty(),
            "anchored recording must embed its savestate header"
        )
        org.junit.jupiter.api.Assertions.assertArrayEquals(
            finalStateLive, finalStateReplayed,
            "anchored live recording must reproduce the same final state when replayed headlessly"
        )
    }

    @Test
    fun `recorder captures the post-power-on state as its first row`() {
        val nes = freshNestlin()
        nes.getController1().setButtonBitmap(Button.A.mask or Button.START.mask)
        repeat(5) { nes.runOneFrame() }
        assertEquals(Button.A.mask or Button.START.mask, nes.getController1().buttons,
            "sanity check: the prelude really did change the controller state")

        nes.powerReset()
        nes.getController1().setButtonBitmap(0)
        nes.getController1().pendingButtons = 0
        nes.getController2().setButtonBitmap(0)
        nes.getController2().pendingButtons = 0
        assertEquals(0, nes.getController1().buttons, "power-on state is no buttons held")

        val recorder = MovieLiveRecorder(nes, "nestest", "base64:x")
        recorder.start()
        nes.runOneFrame()
        val movie = recorder.stopAndSnapshot()

        assertEquals(1, movie.length, "one frame should have produced one row")
        assertEquals(0, movie.inputs[0].controller1,
            "first captured row reflects the post-reset controller state, not the prelude")
    }
}

class ControllerLatchTest {

    @Test
    fun `setButton still writes to buttons for backward compatibility`() {
        val c = Controller()
        c.setButton(Button.A, true)
        assertEquals(Button.A.mask, c.buttons, "setButton writes to live buttons (back-compat)")
    }

    @Test
    fun `commitPendingToButtons copies the pending buffer into the live pad`() {
        val c = Controller()
        c.pendingButtons = Button.A.mask
        assertEquals(0, c.buttons, "buttons is still 0 before the commit")
        c.commitPendingToButtons()
        assertEquals(Button.A.mask, c.buttons, "commit copies pending to buttons")
        assertEquals(Button.A.mask, c.pendingButtons, "commit does not mutate pending")
    }

    @Test
    fun `setButtonBitmap overrides the live pad without touching pending`() {
        val c = Controller()
        c.pendingButtons = Button.A.mask
        c.setButtonBitmap(Button.B.mask)
        assertEquals(Button.B.mask, c.buttons, "latched value visible to the game")
        assertEquals(Button.A.mask, c.pendingButtons, "bitmap setter must not overwrite the keyboard buffer")
    }

    @Test
    fun `pendingButtons reseeds from buttons on saveState-loadState round trip`() {
        val c = Controller()
        c.setButton(Button.A, true)
        c.setButton(Button.B, true)
        c.pendingButtons = c.buttons xor Button.A.mask

        val out = java.io.ByteArrayOutputStream()
        c.saveState(java.io.DataOutputStream(out))
        val restored = Controller()
        restored.loadState(java.io.DataInputStream(java.io.ByteArrayInputStream(out.toByteArray())))

        assertEquals(c.buttons, restored.buttons, "buttons survives round trip")
        assertEquals(restored.buttons, restored.pendingButtons, "pending reseeds from buttons on load")
    }
}
