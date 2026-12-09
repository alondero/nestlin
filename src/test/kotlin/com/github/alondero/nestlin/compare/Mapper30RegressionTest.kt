package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper30
import org.junit.jupiter.api.Test
import java.nio.file.Path

class Mapper30RegressionTest : MapperRegressionTestBase() {

    private val frameNumber = 60

    private fun lizardRom(): Path = resolveRom(
        "NESTLIN_LIZARD_ROM",
        "S:/Media/Nintendo NES/Games/Lizard (USA) (Unl).nes"
    )

    @Test
    fun `unrom 512 PRG bank switches during lizard boot`() {
        assertBankSwitchesDuringBoot(lizardRom(), frameNumber, "prgBank", Mapper30::class.java)
    }

    @Test
    @RequiresMesen2
    fun `lizard render output matches mesen2 at frame N`() {
        assertRenderOutputMatchesMesen2(lizardRom(), frameNumber, "lizard")
    }
}