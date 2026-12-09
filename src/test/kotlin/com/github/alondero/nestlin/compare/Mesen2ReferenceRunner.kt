package com.github.alondero.nestlin.compare

import java.nio.file.Path

object Mesen2ReferenceRunner {

    fun getMesen2Path(): Path = Mesen2Session.mesen2Path()

    fun isMesen2Available(): Boolean = Mesen2Session.isAvailable()

    fun captureFrame(romPath: Path, frameNumber: Int, outputPath: Path) {
        Mesen2Session.forRom(romPath).runToAndCaptureScreenshot(frameNumber, outputPath)
    }
}

class Mesen2NotFoundException(message: String) : RuntimeException(message)
class Mesen2ExecutionException(message: String) : RuntimeException(message)
class Mesen2ScreenshotException(message: String) : RuntimeException(message)
