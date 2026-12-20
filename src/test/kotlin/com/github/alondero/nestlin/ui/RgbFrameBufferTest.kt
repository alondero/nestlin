package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ppu.RESOLUTION_HEIGHT
import com.github.alondero.nestlin.ppu.RESOLUTION_WIDTH
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class RgbFrameBufferTest {

    @Test
    fun `converts frame pixels to packed RGB bytes`() {
        val frames = RgbFrameBuffer()
        val frame = Frame()
        frame[0, 0] = 0x112233
        frame[255, 239] = 0xA0B1C2

        frames.writeFrame(frame)

        var consumed = false
        frames.consumeLatestIfNew { rgb ->
            consumed = true
            assertThat(rgb[0], equalTo(0x11.toByte()))
            assertThat(rgb[1], equalTo(0x22.toByte()))
            assertThat(rgb[2], equalTo(0x33.toByte()))
            val last = rgb.size - 3
            assertThat(rgb[last], equalTo(0xA0.toByte()))
            assertThat(rgb[last + 1], equalTo(0xB1.toByte()))
            assertThat(rgb[last + 2], equalTo(0xC2.toByte()))
        }
        assertThat(consumed, equalTo(true))
    }

    @Test
    fun `consumer sees only the newest frame and then no duplicate`() {
        val frames = RgbFrameBuffer()
        frames.writeFrame(solidFrame(0x10, 0x20, 0x30))
        frames.writeFrame(solidFrame(0x40, 0x50, 0x60))

        var consumeCount = 0
        frames.consumeLatestIfNew { rgb ->
            consumeCount++
            assertThat(rgb[0], equalTo(0x40.toByte()))
            assertThat(rgb[1], equalTo(0x50.toByte()))
            assertThat(rgb[2], equalTo(0x60.toByte()))
        }

        assertThat(consumeCount, equalTo(1))
        assertThat(frames.consumeLatestIfNew { }, equalTo(0L))
    }

    @Test
    fun `snapshot returns the latest complete frame without retaining reusable storage`() {
        val frames = RgbFrameBuffer()
        frames.writeFrame(solidFrame(0x11, 0x22, 0x33))
        val first = frames.snapshotLatest()
        frames.writeFrame(solidFrame(0x44, 0x55, 0x66))
        val second = frames.snapshotLatest()

        assertThat(first[0], equalTo(0x11.toByte()))
        assertThat(first[1], equalTo(0x22.toByte()))
        assertThat(first[2], equalTo(0x33.toByte()))
        assertThat(second[0], equalTo(0x44.toByte()))
        assertThat(second[1], equalTo(0x55.toByte()))
        assertThat(second[2], equalTo(0x66.toByte()))
    }

    @Test
    fun `published bytes do not change when the source frame is reused`() {
        val frames = RgbFrameBuffer()
        val frame = solidFrame(0x12, 0x34, 0x56)
        frames.writeFrame(frame)
        frame.scanlines.forEach { it.fill((0x78 shl 16) or (0x9A shl 8) or 0xBC) }

        val consumedGeneration = frames.consumeLatestIfNew { rgb ->
            assertThat(rgb[0], equalTo(0x12.toByte()))
            assertThat(rgb[1], equalTo(0x34.toByte()))
            assertThat(rgb[2], equalTo(0x56.toByte()))
        }
        assertThat(consumedGeneration, equalTo(1L))
    }

    @Test
    fun `delayed consumer buffer is not rewritten by later producer frames`() {
        val frames = RgbFrameBuffer()
        frames.writeFrame(solidFrame(0x21, 0x32, 0x43))
        val consumerEntered = CountDownLatch(1)
        val producerFinished = CountDownLatch(1)
        val consumeCompleted = AtomicBoolean(false)
        val consumer = thread(start = false) {
            frames.consumeLatestIfNew { rgb ->
                consumerEntered.countDown()
                assertThat(producerFinished.await(2, TimeUnit.SECONDS), equalTo(true))
                assertThat(rgb[0], equalTo(0x21.toByte()))
                assertThat(rgb[1], equalTo(0x32.toByte()))
                assertThat(rgb[2], equalTo(0x43.toByte()))
                consumeCompleted.set(true)
            }
        }

        consumer.start()
        assertThat(consumerEntered.await(2, TimeUnit.SECONDS), equalTo(true))
        frames.writeFrame(solidFrame(0x54, 0x65, 0x76))
        frames.writeFrame(solidFrame(0x87, 0x98, 0xA9))
        producerFinished.countDown()
        consumer.join(2000)

        assertThat(consumer.isAlive, equalTo(false))
        assertThat(consumeCompleted.get(), equalTo(true))
    }

    private fun solidFrame(red: Int, green: Int, blue: Int): Frame {
        val frame = Frame()
        val pixel = (red shl 16) or (green shl 8) or blue
        for (y in 0 until RESOLUTION_HEIGHT) {
            for (x in 0 until RESOLUTION_WIDTH) {
                frame[x, y] = pixel
            }
        }
        return frame
    }
}
