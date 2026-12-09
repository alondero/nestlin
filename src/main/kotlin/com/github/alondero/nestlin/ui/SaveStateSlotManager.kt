package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.ppu.RESOLUTION_HEIGHT
import com.github.alondero.nestlin.ppu.RESOLUTION_WIDTH
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.imageio.ImageIO

class SaveStateSlotManager(
    private val nestlin: Nestlin,
    private val savestatesDir: Path = Paths.get("savestates")
) {

    init {
        Files.createDirectories(savestatesDir)
    }

    val romCrcString: String
        get() {
            val game = nestlin.cpu.currentGame
                ?: throw IllegalStateException("No ROM loaded; cannot compute slot CRC")
            return "%08X".format(game.crc.value)
        }

    fun statePath(slot: Int): Path =
        requireValidSlot(slot).let { savestatesDir.resolve("$romCrcString.slot-$it.nstl") }

    fun thumbnailPath(slot: Int): Path =
        requireValidSlot(slot).let { savestatesDir.resolve("$romCrcString.slot-$it.png") }

    fun exists(slot: Int): Boolean = Files.exists(statePath(slot))

    fun lastModifiedMillis(slot: Int): Long? {
        val path = statePath(slot)
        return try {
            Files.getLastModifiedTime(path).toMillis()
        } catch (e: java.nio.file.NoSuchFileException) {
            null
        }
    }

    fun save(slot: Int, stateBytes: ByteArray, frameRgb: ByteArray) {
        requireValidSlot(slot)
        require(frameRgb.size == FRAME_BYTES) {
            "Frame buffer must be $FRAME_BYTES bytes (256*240*3 RGB), got ${frameRgb.size}"
        }

        val stateFile = statePath(slot)
        Files.write(stateFile, stateBytes)

        val image = BufferedImage(RESOLUTION_WIDTH, RESOLUTION_HEIGHT, BufferedImage.TYPE_INT_RGB)
        var byteIndex = 0
        for (y in 0 until RESOLUTION_HEIGHT) {
            for (x in 0 until RESOLUTION_WIDTH) {
                val r = frameRgb[byteIndex++].toInt() and 0xFF
                val g = frameRgb[byteIndex++].toInt() and 0xFF
                val b = frameRgb[byteIndex++].toInt() and 0xFF
                image.setRGB(x, y, (r shl 16) or (g shl 8) or b)
            }
        }
        ImageIO.write(image, "PNG", thumbnailPath(slot).toFile()).also { ok ->
            if (!ok) throw java.io.IOException(
                "PNG writer not available or failed for ${thumbnailPath(slot)}"
            )
        }
    }

    fun loadStateBytes(slot: Int): ByteArray {
        requireValidSlot(slot)
        return Files.readAllBytes(statePath(slot))
    }

    private fun requireValidSlot(slot: Int): Int {
        require(slot in 1..9) { "Slot must be in 1..9, got $slot" }
        return slot
    }

    companion object {
        const val FRAME_BYTES: Int = RESOLUTION_WIDTH * RESOLUTION_HEIGHT * 3
    }
}
