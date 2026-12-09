package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Controller.Button
import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.testutil.spinLoopRom
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.containsSubstring
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class MovieCommandsTest {

    private fun freshNestlin(): Nestlin =
        Nestlin().apply {
            config.speedThrottlingEnabled = false
            loadBytes(spinLoopRom(), "spin-reset")
        }.also { it.powerReset() }


    @Test
    fun `FM2 commands field round-trips through write and read`() {
        val movie = Movie(
            romFilename = "test",
            romChecksum = "base64:x",
            inputs = listOf(
                MovieInput(controller1 = 0, commands = 0),
                MovieInput(controller1 = 0, commands = 1),
                MovieInput(controller1 = 0, commands = 2),
                MovieInput(controller1 = 0, commands = 3),
            )
        )

        val parsed = Fm2Format.read(Fm2Format.write(movie))

        assertThat(
            parsed.inputs.map { it.commands },
            equalTo(listOf(0, 1, 2, 3)),
        )
    }

    @Test
    fun `FM2 commands field writes the decimal command value into the row prefix`() {
        val movie = Movie(
            romFilename = "test",
            romChecksum = "base64:x",
            inputs = listOf(
                MovieInput(controller1 = 0, commands = 1),
                MovieInput(controller1 = 0, commands = 2),
            )
        )

        val text = Fm2Format.write(movie)
        assertThat(text, containsSubstring("|1|"))
        assertThat(text, containsSubstring("|2|"))
    }


    @Test
    fun `soft reset command preserves internal RAM during replay`() {
        val nes = freshNestlin()
        repeat(20) { nes.runOneFrame() }

        nes.pokeMemory(0x0042, 0x42.toByte())
        nes.pokeMemory(0x0200, 0x99.toByte())
        assertThat(nes.peekMemory(0x0042), equalTo(0x42.toByte()))

        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = 0, commands = Movie.SOFT_RESET)),
        )
        MoviePlayer().replayInto(nes, movie)

        assertThat(nes.peekMemory(0x0042), equalTo(0x42.toByte()))
        assertThat(nes.peekMemory(0x0200), equalTo(0x99.toByte()))
    }

    @Test
    fun `hard reset command clears internal RAM during replay`() {
        val nes = freshNestlin()
        repeat(20) { nes.runOneFrame() }

        nes.pokeMemory(0x0042, 0x42.toByte())
        nes.pokeMemory(0x0200, 0x99.toByte())

        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = 0, commands = Movie.HARD_RESET)),
        )
        MoviePlayer().replayInto(nes, movie)

        assertThat(nes.peekMemory(0x0042), equalTo(0xFF.toByte()))
        assertThat(nes.peekMemory(0x0200), equalTo(0xFF.toByte()))
    }

    @Test
    fun `reset and input on the same row are both applied`() {
        val nes = freshNestlin()
        repeat(20) { nes.runOneFrame() }
        nes.pokeMemory(0x0042, 0x42.toByte())

        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(
                MovieInput(controller1 = Button.A.mask, commands = Movie.SOFT_RESET)
            )
        )
        MoviePlayer().replayInto(nes, movie)

        assertThat(nes.peekMemory(0x0042), equalTo(0x42.toByte()))
    }

    @Test
    fun `commands field takes effect at the START of a frame, before input latch`() {
        val nes = freshNestlin()
        nes.getController1().setButtonBitmap(Button.B.mask)

        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(
                MovieInput(controller1 = Button.A.mask, commands = Movie.HARD_RESET)
            )
        )
        MoviePlayer().replayInto(nes, movie)

        assertThat(nes.getController1().buttons, equalTo(Button.A.mask))
    }

    @Test
    fun `commands field with value 0 leaves state unchanged`() {
        val nes = freshNestlin()
        repeat(20) { nes.runOneFrame() }
        nes.pokeMemory(0x0042, 0x42.toByte())

        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = Button.A.mask, commands = 0)),
        )
        MoviePlayer().replayInto(nes, movie)

        assertThat(nes.peekMemory(0x0042), equalTo(0x42.toByte()))
        assertThat(nes.getController1().buttons, equalTo(Button.A.mask))
    }


    @Test
    fun `MovieLivePlayer honours soft-reset commands on its primed row`() {
        val nes = freshNestlin()
        repeat(20) { nes.runOneFrame() }
        nes.pokeMemory(0x0042, 0x42.toByte())

        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = 0, commands = Movie.SOFT_RESET)),
        )
        val player = MovieLivePlayer(nes, movie)
        player.start()

        assertThat(nes.peekMemory(0x0042), equalTo(0x42.toByte()))
        player.stop()
    }

    @Test
    fun `MovieLivePlayer honours hard-reset commands fired from the latch hook`() {
        val nes = freshNestlin()
        repeat(20) { nes.runOneFrame() }
        nes.pokeMemory(0x0042, 0x42.toByte())

        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(
                MovieInput(controller1 = 0, commands = Movie.HARD_RESET),
            ),
        )
        val player = MovieLivePlayer(nes, movie)
        player.start()

        assertThat(nes.peekMemory(0x0042), equalTo(0xFF.toByte()))
        player.stop()
    }

    @Test
    fun `MovieLivePlayer fires a mid-movie reset command at the latch boundary`() {
        val nes = freshNestlin()
        repeat(20) { nes.runOneFrame() }
        nes.pokeMemory(0x0042, 0x42.toByte())

        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            inputs = listOf(
                MovieInput(controller1 = 0),
                MovieInput(controller1 = 0, commands = Movie.HARD_RESET),
            ),
        )
        val player = MovieLivePlayer(nes, movie)
        player.start()

        nes.runOneFrame()

        assertThat(nes.peekMemory(0x0042), equalTo(0xFF.toByte()))
        player.stop()
    }
}
