package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.movie.Fm2Format
import com.github.alondero.nestlin.movie.runOneFrame
import com.github.alondero.nestlin.toUnsignedInt
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class AkiraFreezeRegressionTest {

    private val rom: Path = Paths.get("S:/Media/Nintendo NES/Games/Akira (Japan) (Translated En).nes")
    private val fm2: Path = Paths.get(
        "X:/src/nestlin/.claude/worktrees/dark-tough-owl/build/repro-141/Akira (Japan) (Translated En) - hang.fm2"
    )

    @Test
    fun `Akira does not freeze on the title to gameplay transition (issue 141)`() {
        assumeTrue(Files.isRegularFile(rom), "Akira ROM not on disk at $rom; skipping")
        assumeTrue(Files.isRegularFile(fm2), "Akira FM2 not in build/repro-141; skipping")

        val movie = Fm2Format.read(Files.readString(fm2))
        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(rom)
            powerReset()
        }

        for (i in 0 until movie.length) {
            val row = movie.inputs[i]
            nestlin.getController1().setButtonBitmap(row.controller1)
            nestlin.getController2().setButtonBitmap(row.controller2)
            nestlin.runOneFrame()
        }

        val pam = nestlin.memory.ppuAddressedMemory
        val livePaletteEntries = (0 until 0x20).count {
            pam.ppuInternalMemory[0x3F00 + it].toUnsignedInt() != 0x0F
        }
        val sprite0Tile = pam.objectAttributeMemory[1].toUnsignedInt()

        val distinctRgb = livePaletteEntries

        Assertions.assertTrue(
            livePaletteEntries > 4,
            "Akira palette is wedged to all-black (\$0F, ${livePaletteEntries}/32 entries live). " +
                "The post-Start NMI handler is taking the wrong branch — sprite-0 hit " +
                "never fires so the game loops at PC=\$C273 polling \$2002 bit 6. See issue #141."
        )
        Assertions.assertNotEquals(
            0x00, sprite0Tile,
            "OAM sprite 0 tile is \$00 — NMI handler's OAM-copy path at \$C1A6 " +
                "was bypassed, so no real sprite-0 is rendered and the raster-split " +
                "polling loop at \$C273 never sees bit 6 set."
        )
    }
}
