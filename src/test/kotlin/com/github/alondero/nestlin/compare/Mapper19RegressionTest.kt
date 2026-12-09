package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper19
import org.junit.jupiter.api.Test
import java.nio.file.Path

class Mapper19RegressionTest : MapperRegressionTestBase() {

    private val frameNumber = 60

    private fun kaijuuMonogatariRom(): Path = resolveRom(
        "NESTLIN_KAIJUU_MONOGATARI_ROM",
        "S:/Media/Nintendo NES/Games/Kaijuu Monogatari (Japan) (Translated En).nes"
    )

    @Test
    fun `namco 163 prg bank switches during kaijuu monogatari boot`() {
        assertBankSwitchesDuringBoot(
            kaijuuMonogatariRom(), frameNumber, "prgBank0", Mapper19::class.java
        )
    }

    @Test
    @RequiresMesen2
    fun `kaijuu monogatari render output matches mesen2 at frame N`() {
        assertRenderOutputMatchesMesen2(
            kaijuuMonogatariRom(), frameNumber, "kaijuu-monogatari"
        )
    }
}
