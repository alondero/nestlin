package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.compare.Mesen2ReferenceRunner
import com.github.alondero.nestlin.compare.RequiresMesen2
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

@RequiresMesen2
class Mapper64KlaxMesen2ScreenshotTest {

    @Test
    fun `mesen2 klax screenshot at frame 600`() {
        val rom = Paths.get("S:/Media/Nintendo NES/Games/Klax (USA) (Unl).nes")
        val outDir = Paths.get("build/reports/klax-screenshots")
        Files.createDirectories(outDir)
        val outPath = outDir.resolve("mesen2-klax-frame600.png")

        Mesen2ReferenceRunner.captureFrame(rom, 600, outPath)
        println("Saved $outPath")
    }
}
