package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.gamepak.Mapper2
import org.junit.jupiter.api.Test
import java.nio.file.Path

class Mapper2RegressionTest : MapperRegressionTestBase() {

    private val frameNumber = 120

    private fun paperboy2Rom(): Path = resolveRom(
        "NESTLIN_PAPERBOY2_ROM",
        "S:/Media/Nintendo NES/Games/Paperboy 2 (USA).nes"
    )

    @Test
    fun `uorom PRG bank switches during paperboy 2 boot`() {
        assertBankSwitchesDuringBoot(paperboy2Rom(), frameNumber, "prgBank", Mapper2::class.java)
    }

    @Test
    @RequiresMesen2
    fun `paperboy 2 CHR RAM matches mesen2 at frame N`() {
        assertChrMatchesMesen2(paperboy2Rom(), frameNumber, "paperboy-2")
    }
}
