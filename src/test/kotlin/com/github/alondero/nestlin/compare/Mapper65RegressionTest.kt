package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper65
import org.junit.jupiter.api.Test
import java.nio.file.Path

class Mapper65RegressionTest : MapperRegressionTestBase() {

    private val frameNumber = 120

    private fun spartanX2Rom(): Path = resolveRom(
        "NESTLIN_SPARTAN_X2_ROM",
        "S:/Media/Nintendo NES/Games/Spartan X 2 (Japan) (Translated En).nes"
    )

    @Test
    fun `irem h3001 prg bank 0 switches during spartan x 2 boot`() {
        assertBankSwitchesDuringBoot(spartanX2Rom(), frameNumber, "prgBank0", Mapper65::class.java)
    }

    @Test
    @RequiresMesen2
    fun `spartan x 2 render output matches mesen2 at frame N`() {
        assertRenderOutputMatchesMesen2(spartanX2Rom(), frameNumber, "spartan-x2")
    }
}
