package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.ui.FrameListener
import com.github.alondero.nestlin.ppu.Frame
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger

class MapperVerificationTest {

    private fun verifyMapper(romPath: Path, mapperId: Int, durationSeconds: Int = 15, requiredFrames: Int = 3) {
        val nonBlackFrameCount = AtomicInteger(0)
        val frameCountRef = intArrayOf(0)
        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = true
            load(romPath)
            var frameCount = 0
            addFrameListener(object : FrameListener {
                override fun frameUpdated(frame: Frame) {
                    frameCountRef[0] = frameCount
                    if (frameCount > 0 && frameCount % 180 == 0) {
                        val nonBlackPixels = frame.scanlines
                            .sumOf { scanline -> scanline.count { it != 0x000000 } }
                        if (nonBlackPixels > 0) {
                            nonBlackFrameCount.incrementAndGet()
                            println("[MapperVerification] Mapper $mapperId: frame $frameCount has $nonBlackPixels non-black pixels")
                        } else {
                            println("[MapperVerification] Mapper $mapperId: frame $frameCount is all black")
                        }
                    }
                    if (frameCount > (durationSeconds + 2) * 60) stop()
                    frameCount++
                }
            })
        }
        nestlin.powerReset()
        nestlin.start()

        println("[MapperVerification] Mapper $mapperId: nonBlackFrameCount = ${nonBlackFrameCount.get()} (at frame ${frameCountRef[0]})")
        assert(nonBlackFrameCount.get() >= requiredFrames) {
            "Expected at least $requiredFrames non-black frames, got ${nonBlackFrameCount.get()}. " +
                    "Mapper $mapperId may not be working correctly."
        }
    }

    @Test
    fun `Mapper 3 - Paperboy runs without black screen`() {
        val romPath = Path.of("S:\\Media\\Nintendo NES\\Games\\Paperboy (USA).nes")
        if (!Files.exists(romPath)) {
            println("[SKIP] ROM not found: $romPath")
            return
        }

        val gamePak = com.github.alondero.nestlin.gamepak.GamePak(Files.readAllBytes(romPath))
        println("[MapperVerification] Paperboy: PRG ROM = ${gamePak.programRom.size / 1024}KB, " +
                "CHR ROM = ${gamePak.chrRom.size / 1024}KB, mapper = ${gamePak.header.mapper}")

        verifyMapper(romPath, mapperId = 3)
    }

    @Test
    fun `Mapper 2 - Castlevania runs without black screen`() {
        val romPath = Path.of("S:\\Media\\Nintendo NES\\Games\\Castlevania (USA) (Rev A).nes")
        if (!Files.exists(romPath)) {
            println("[SKIP] ROM not found: $romPath")
            return
        }

        val gamePak = com.github.alondero.nestlin.gamepak.GamePak(Files.readAllBytes(romPath))
        val prgKB = gamePak.programRom.size / 1024
        println("[MapperVerification] Castlevania: PRG ROM = ${prgKB}KB, " +
                "CHR ROM = ${gamePak.chrRom.size / 1024}KB, mapper = ${gamePak.header.mapper}")

        println("[MapperVerification] Castlevania uses UNROM variant with 16KB PRG banking")

        verifyMapper(romPath, mapperId = 2)
    }

    @Test
    fun `Mapper 7 - Marble Madness runs without black screen`() {
        val romPath = Path.of("S:\\Media\\Nintendo NES\\Games\\Marble Madness (USA).nes")
        if (!Files.exists(romPath)) {
            println("[SKIP] ROM not found: $romPath")
            return
        }

        val gamePak = GamePak(Files.readAllBytes(romPath))
        println("[MapperVerification] Marble Madness: PRG ROM = ${gamePak.programRom.size / 1024}KB, " +
                "CHR RAM = ${gamePak.chrRom.size / 1024}KB (CHR RAM, no CHR ROM), mapper = ${gamePak.header.mapper}")

        verifyMapper(romPath, mapperId = 7)
    }

    @Test
    fun `Mapper 7 - R C Pro-Am runs without black screen`() {
        val romPath = Path.of("S:\\Media\\Nintendo NES\\Games\\R.C. Pro-Am (USA) (Rev A).nes")
        if (!Files.exists(romPath)) {
            println("[SKIP] ROM not found: $romPath")
            return
        }

        val gamePak = GamePak(Files.readAllBytes(romPath))
        println("[MapperVerification] R.C. Pro-Am: PRG ROM = ${gamePak.programRom.size / 1024}KB, " +
                "CHR RAM = ${gamePak.chrRom.size / 1024}KB, mapper = ${gamePak.header.mapper}")

        verifyMapper(romPath, mapperId = 7)
    }

    @Test
    fun `Mapper 66 - Super Mario Bros Duck Hunt runs without black screen`() {
        val romPath = Path.of("S:\\Media\\Nintendo NES\\Games\\Super Mario Bros. + Duck Hunt (USA).nes")
        if (!Files.exists(romPath)) {
            println("[SKIP] ROM not found: $romPath")
            return
        }

        val gamePak = GamePak(Files.readAllBytes(romPath))
        println("[MapperVerification] SMB+Duck Hunt: PRG ROM = ${gamePak.programRom.size / 1024}KB, " +
                "CHR ROM = ${gamePak.chrRom.size / 1024}KB, mapper = ${gamePak.header.mapper}")

        verifyMapper(romPath, mapperId = 66, durationSeconds = 20, requiredFrames = 3)
    }

    @Test
    fun `Mapper 66 - Dragon Power runs without black screen`() {
        val romPath = Path.of("S:\\Media\\Nintendo NES\\Games\\Dragon Power (USA).nes")
        if (!Files.exists(romPath)) {
            println("[SKIP] ROM not found: $romPath")
            return
        }

        val gamePak = GamePak(Files.readAllBytes(romPath))
        println("[MapperVerification] Dragon Power: PRG ROM = ${gamePak.programRom.size / 1024}KB, " +
                "CHR ROM = ${gamePak.chrRom.size / 1024}KB, mapper = ${gamePak.header.mapper}")

        verifyMapper(romPath, mapperId = 66, durationSeconds = 15, requiredFrames = 3)
    }

    @Test
    fun `Mapper 66 - Gumshoe runs without black screen`() {
        val romPath = Path.of("S:\\Media\\Nintendo NES\\Games\\Gumshoe (USA, Europe).nes")
        if (!Files.exists(romPath)) {
            println("[SKIP] ROM not found: $romPath")
            return
        }

        val gamePak = GamePak(Files.readAllBytes(romPath))
        println("[MapperVerification] Gumshoe: PRG ROM = ${gamePak.programRom.size / 1024}KB, " +
                "CHR ROM = ${gamePak.chrRom.size / 1024}KB, mapper = ${gamePak.header.mapper}")

        verifyMapper(romPath, mapperId = 66, durationSeconds = 15, requiredFrames = 3)
    }

    @Test
    fun `Mapper 66 - Doraemon runs without black screen`() {
        val romPath = Path.of("S:\\Media\\Nintendo NES\\Games\\Doraemon (Japan) (Rev A).nes")
        if (!Files.exists(romPath)) {
            println("[SKIP] ROM not found: $romPath")
            return
        }

        val gamePak = GamePak(Files.readAllBytes(romPath))
        println("[MapperVerification] Doraemon: PRG ROM = ${gamePak.programRom.size / 1024}KB, " +
                "CHR ROM = ${gamePak.chrRom.size / 1024}KB, mapper = ${gamePak.header.mapper}")

        verifyMapper(romPath, mapperId = 66, durationSeconds = 15, requiredFrames = 3)
    }
}
