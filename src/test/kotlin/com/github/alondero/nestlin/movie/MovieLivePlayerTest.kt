package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Controller
import com.github.alondero.nestlin.Controller.Button
import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.testutil.TestRoms
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MovieLivePlayerTest {

    private fun freshNestlin(): Nestlin =
        Nestlin().apply {
            config.speedThrottlingEnabled = false
            loadBytes(TestRoms.nestestBytes())
        }.also { it.powerReset() }

    @Test
    fun `player latches row N before frame N starts`() {
        val nes = freshNestlin()
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(
                MovieInput(controller1 = Button.A.mask),
                MovieInput(controller1 = Button.B.mask),
                MovieInput(controller1 = Button.A.mask or Button.RIGHT.mask),
            )
        )
        val player = MovieLivePlayer(nes, movie)
        player.start()

        assertEquals(Button.A.mask, nes.getController1().buttons, "row 0 primed at start()")
        assertEquals(0, player.currentRow, "currentRow is 0 after priming row 0")

        nes.runOneFrame()
        assertEquals(Button.B.mask, nes.getController1().buttons, "row 1 latched after first frame end")
        assertEquals(1, player.currentRow)

        nes.runOneFrame()
        assertEquals(Button.A.mask or Button.RIGHT.mask, nes.getController1().buttons)
        assertEquals(2, player.currentRow)

        nes.runOneFrame()
        assertTrue(player.isFinished, "player should be finished after the last row")
    }

    @Test
    fun `isFinished is true once the last row has been latched`() {
        val nes = freshNestlin()
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = Button.A.mask))
        )
        val player = MovieLivePlayer(nes, movie)
        player.start()
        assertEquals(false, player.isFinished, "after start() with 1 row, no frame has run yet → not finished")
        nes.runOneFrame()
        assertTrue(player.isFinished, "isFinished should be true after frame 0 ends")
    }

    @Test
    fun `stop detaches the latch hook so further frames do not advance the row index`() {
        val nes = freshNestlin()
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = (0 until 10).map { MovieInput(controller1 = it) }
        )
        val player = MovieLivePlayer(nes, movie)
        player.start()
        nes.runOneFrame()
        player.stop()
        val rowBefore = player.currentRow
        nes.runOneFrame()
        nes.runOneFrame()
        assertEquals(rowBefore, player.currentRow, "row index must not change after stop()")
    }

    @Test
    fun `live player and headless player produce the same final save state`() {
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:any",
            inputs = (0 until 60).map { frame ->
                val c1 = when (frame % 4) {
                    0 -> 0
                    1 -> Button.A.mask
                    2 -> Button.A.mask or Button.RIGHT.mask
                    else -> Button.START.mask
                }
                MovieInput(controller1 = c1)
            }
        )

        val liveNes = freshNestlin()
        val livePlayer = MovieLivePlayer(liveNes, movie)
        livePlayer.start()
        repeat(movie.length) { liveNes.runOneFrame() }
        val liveBytes = java.io.ByteArrayOutputStream().also { liveNes.saveState(it) }.toByteArray()

        val headlessNes = freshNestlin()
        MoviePlayer().replayInto(headlessNes, movie)
        val headlessBytes = java.io.ByteArrayOutputStream().also { headlessNes.saveState(it) }.toByteArray()

        assertTrue(
            liveBytes.contentEquals(headlessBytes),
            "live and headless replay must converge to the same final state",
        )
    }
}
