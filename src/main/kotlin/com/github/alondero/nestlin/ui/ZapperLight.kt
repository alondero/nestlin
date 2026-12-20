package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.ZAPPER_BRIGHTNESS_THRESHOLD
import com.github.alondero.nestlin.ppu.Frame

internal fun zapperLightDetected(frame: Frame, aim: Int): Boolean {
    if (aim < 0) return false
    val px = (aim shr 8) and 0xFF
    val py = aim and 0xFF
    val rgb = frame[px, py]
    val brightness = ((rgb shr 16) and 0xFF) + ((rgb shr 8) and 0xFF) + (rgb and 0xFF)
    return brightness > ZAPPER_BRIGHTNESS_THRESHOLD
}

internal fun packZapperLightSnapshot(aim: Int, detected: Boolean): Int =
    ((aim + 1) shl 1) or if (detected) 1 else 0

internal fun zapperSnapshotLight(snapshot: Int, aim: Int): Boolean =
    ((snapshot shr 1) - 1) == aim && (snapshot and 1) != 0
