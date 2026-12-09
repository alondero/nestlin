package com.github.alondero.nestlin.compare

import java.nio.file.Path
import java.nio.file.Paths

object Mesen2StateCapturer {

    fun getMesen2Path(): Path = Mesen2Session.mesen2Path()

    fun isMesen2Available(): Boolean = Mesen2Session.isAvailable()

    fun captureState(romPath: Path, frameNumber: Int): EmulatorStateSnapshot =
        Mesen2Session.forRom(romPath).runToAndCaptureState(frameNumber)
}
