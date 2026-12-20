package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ppu.RESOLUTION_HEIGHT
import com.github.alondero.nestlin.ppu.RESOLUTION_WIDTH

class RgbFrameBuffer(
    private val width: Int = RESOLUTION_WIDTH,
    private val height: Int = RESOLUTION_HEIGHT,
) {
    private val lock = Any()
    private val writeLock = Any()
    private val consumeLock = Any()
    private val buffers = Array(3) { ByteArray(width * height * 3) }
    private var writeIndex = 0
    private var readyIndex = 1
    private var displayIndex = 2
    private var latestIndex = displayIndex
    private var readyGeneration = 0L
    private var displayGeneration = 0L

    fun writeFrame(frame: Frame): Long = synchronized(writeLock) {
        val target = synchronized(lock) { buffers[writeIndex] }
        convert(frame, target)
        synchronized(lock) {
            val previousReady = readyIndex
            readyIndex = writeIndex
            writeIndex = previousReady
            latestIndex = readyIndex
            ++readyGeneration
        }
    }

    fun consumeLatestIfNew(consumer: (ByteArray) -> Unit): Long = synchronized(consumeLock) {
        val selected = synchronized(lock) {
            if (readyGeneration == displayGeneration) {
                null
            } else {
                val previousDisplay = displayIndex
                displayIndex = readyIndex
                readyIndex = previousDisplay
                displayGeneration = readyGeneration
                buffers[displayIndex] to displayGeneration
            }
        } ?: return@synchronized 0L
        consumer(selected.first)
        selected.second
    }

    fun snapshotLatest(): ByteArray = synchronized(lock) {
        buffers[latestIndex].copyOf()
    }

    private fun convert(frame: Frame, target: ByteArray) {
        var index = 0
        for (y in 0 until height) {
            val scanline = frame.scanlines[y]
            for (x in 0 until width) {
                val pixel = scanline[x]
                target[index] = (pixel shr 16).toByte()
                target[index + 1] = (pixel shr 8).toByte()
                target[index + 2] = pixel.toByte()
                index += 3
            }
        }
    }
}
