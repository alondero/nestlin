package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Controller
import com.github.alondero.nestlin.Controller.Button
import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.testutil.testRom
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
    fun `player applies fourscore rows to all controllers and restores prior devices on stop`() {
        val nes = freshNestlin()
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            fourscore = true,
            inputs = listOf(
                MovieInput(
                    controller1 = Button.A.mask,
                    controller2 = Button.B.mask,
                    controller3 = Button.START.mask,
                    controller4 = Button.RIGHT.mask,
                )
            )
        )
        val player = MovieLivePlayer(nes, movie)

        player.start()

        assertEquals(com.github.alondero.nestlin.input.InputDevice.DeviceType.FOURSCORE, nes.memory.portType(0))
        assertEquals(com.github.alondero.nestlin.input.InputDevice.DeviceType.FOURSCORE, nes.memory.portType(1))
        assertEquals(Button.A.mask, nes.getController1().buttons)
        assertEquals(Button.B.mask, nes.getController2().buttons)
        assertEquals(Button.START.mask, nes.getController3().buttons)
        assertEquals(Button.RIGHT.mask, nes.getController4().buttons)

        player.stop()

        assertEquals(com.github.alondero.nestlin.input.InputDevice.DeviceType.STANDARD_GAMEPAD, nes.memory.portType(0))
        assertEquals(com.github.alondero.nestlin.input.InputDevice.DeviceType.STANDARD_GAMEPAD, nes.memory.portType(1))
    }

    @Test
    fun `player applies zapper trigger rows and restores prior devices on stop`() {
        val nes = freshNestlin()
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            port1 = Movie.PORT_ZAPPER,
            inputs = listOf(
                MovieInput(
                    controller1 = 0,
                    zapper2 = MovieZapperInput(x = 10, y = 20, button = 1, bogo = 5),
                )
            )
        )
        val player = MovieLivePlayer(nes, movie)

        player.start()

        assertEquals(com.github.alondero.nestlin.input.InputDevice.DeviceType.ZAPPER, nes.memory.portType(1))
        assertTrue(nes.memory[0x4017].toInt() and 0x10 != 0, "zapper trigger bit must be present on $4017")

        player.stop()

        assertEquals(com.github.alondero.nestlin.input.InputDevice.DeviceType.STANDARD_GAMEPAD, nes.memory.portType(1))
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
    @Test
    fun `live player and headless player produce the same fourscore final save state`() {
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:any",
            fourscore = true,
            inputs = (0 until 30).map { frame ->
                MovieInput(
                    controller1 = if (frame % 2 == 0) Button.A.mask else 0,
                    controller2 = if (frame % 3 == 0) Button.B.mask else 0,
                    controller3 = if (frame % 5 == 0) Button.START.mask else 0,
                    controller4 = if (frame % 7 == 0) Button.RIGHT.mask else 0,
                )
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
            "live and headless fourscore replay must converge to the same final state",
        )
    }



    @Test
    fun `stop restores battery ram captured before an anchored movie`() {
        val rom = testRom {
            mapper = 1
            battery = true
            prgKb = 16
            chrKb = 0
            prg[0x0000] = 0x4C.toByte()
            prg[0x0001] = 0x00.toByte()
            prg[0x0002] = 0xC0.toByte()
            prg[0x3FFC] = 0x00.toByte()
            prg[0x3FFD] = 0xC0.toByte()
        }
        val nes = Nestlin().apply {
            config.speedThrottlingEnabled = false
            loadBytes(rom, "battery-mmc1")
        }
        nes.powerReset()
        nes.memory.mapper!!.cpuWrite(0x6000, 0x42.toByte())

        val anchorNestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            loadBytes(rom, "battery-mmc1")
        }
        anchorNestlin.powerReset()
        anchorNestlin.memory.mapper!!.cpuWrite(0x6000, 0x99.toByte())
        val movie = Movie(
            romFilename = "battery-mmc1",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = 0)),
            savestateBase64 = MovieAnchor.capture(anchorNestlin),
        )

        val player = MovieLivePlayer(nes, movie)
        player.start()
        assertEquals(0x99.toByte(), nes.memory.mapper!!.cpuRead(0x6000), "anchor should be active during playback")
        player.stop()

        assertEquals(0x42.toByte(), nes.memory.mapper!!.cpuRead(0x6000), "stop must restore the player's battery RAM")
    }

    @Test
    fun `stop keeps volatile ram installed by an anchored movie on a game without battery`() {
        val rom = testRom {
            mapper = 1
            battery = false
            prgKb = 16
            chrKb = 0
            prg[0x0000] = 0x4C.toByte()
            prg[0x0001] = 0x00.toByte()
            prg[0x0002] = 0xC0.toByte()
            prg[0x3FFC] = 0x00.toByte()
            prg[0x3FFD] = 0xC0.toByte()
        }
        val nes = Nestlin().apply {
            config.speedThrottlingEnabled = false
            loadBytes(rom, "volatile-mmc1")
        }
        nes.powerReset()
        nes.memory.mapper!!.cpuWrite(0x6000, 0x42.toByte())

        val anchorNestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            loadBytes(rom, "volatile-mmc1")
        }
        anchorNestlin.powerReset()
        anchorNestlin.memory.mapper!!.cpuWrite(0x6000, 0x99.toByte())
        val movie = Movie(
            romFilename = "volatile-mmc1",
            romChecksum = "base64:x",
            inputs = listOf(MovieInput(controller1 = 0)),
            savestateBase64 = MovieAnchor.capture(anchorNestlin),
        )

        val player = MovieLivePlayer(nes, movie)
        player.start()
        assertEquals(0x99.toByte(), nes.memory.mapper!!.cpuRead(0x6000), "anchor should be active during playback")
        player.stop()

        assertEquals(0x99.toByte(), nes.memory.mapper!!.cpuRead(0x6000), "stop must not rewind volatile RAM on a game without battery")
    }

    @Test
    fun `stop clears rewind snapshots captured while temporary movie devices were installed`() {
        val nes = freshNestlin()
        val movie = Movie(
            romFilename = "nestest",
            romChecksum = "base64:x",
            fourscore = true,
            inputs = (0 until 5).map { MovieInput(controller1 = it) }
        )
        val player = MovieLivePlayer(nes, movie)
        player.start()
        repeat(3) { nes.runOneFrame() }

        assertTrue(nes.rewindBufferSize() > 0, "playback should have captured rewind history")

        player.stop()

        assertEquals(0, nes.rewindBufferSize(), "retired movie-device states must not re-enter normal play through rewind")
    }


}
