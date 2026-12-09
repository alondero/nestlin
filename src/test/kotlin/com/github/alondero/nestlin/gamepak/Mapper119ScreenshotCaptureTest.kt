package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.compare.Mesen2ReferenceRunner
import com.github.alondero.nestlin.compare.NestlinHeadlessRunner
import com.github.alondero.nestlin.compare.RequiresMesen2
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

@RequiresMesen2
class Mapper119ScreenshotCaptureTest {

    private val roms = listOf(
        "Pin-Bot (USA)" to Paths.get("S:/Media/Nintendo NES/Games/Pin-Bot (USA).nes"),
        "High Speed (USA)" to Paths.get("S:/Media/Nintendo NES/Games/High Speed (USA).nes")
    )
    private val frames = listOf(120, 180, 240)
    private val screenshotDiffsRoot = Paths.get("build/reports/screenshot-diffs")
    private val mapper119Root = Paths.get("build/reports/mapper119-screenshots")

    @Test
    fun `capture Nestlin + Mesen2 PNGs for both MMC6 ROMs`() {
        Files.createDirectories(mapper119Root)
        for ((name, rom) in roms) {
            val slug = name.lowercase().replace(" ", "-")
            for (frame in frames) {
                val perFrameDir = screenshotDiffsRoot.resolve("$slug-frame-$frame")
                Files.createDirectories(perFrameDir)
                val nestlinPng = perFrameDir.resolve("nestlin.png")
                val mesen2Png = perFrameDir.resolve("mesen2.png")
                NestlinHeadlessRunner.captureFrame(rom, frame, nestlinPng)
                Mesen2ReferenceRunner.captureFrame(rom, frame, mesen2Png)
                NestlinHeadlessRunner.captureFrame(rom, frame, mapper119Root.resolve("$slug-nestlin-frame$frame.png"))
                Mesen2ReferenceRunner.captureFrame(rom, frame, mapper119Root.resolve("$slug-mesen2-frame$frame.png"))
                println("Captured $nestlinPng")
                println("Captured $mesen2Png")
            }
        }
    }
}