package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.ui.FrameListener
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.greaterThanOrEqualTo
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class Issue13FrameBufferConcurrencyTest {

    private fun newPpu(): Ppu = Ppu(Memory()).apply { region = Region.NTSC }

    private fun driveFrames(ppu: Ppu, targetFrames: Int, sink: (Frame) -> Unit): CountDownLatch {
        val done = CountDownLatch(targetFrames)
        ppu.addFrameListener(object : FrameListener {
            override fun frameUpdated(frame: Frame) {
                sink(frame)
                done.countDown()
            }
        })
        Thread {
            while (done.count > 0) ppu.tick()
        }.also { it.isDaemon = true }.start()
        check(done.await(10, TimeUnit.SECONDS)) {
            "PPU did not produce $targetFrames frames in 10s"
        }
        return done
    }

    @Test
    fun `listeners see exactly two distinct frame buffers across many frames`() {
        val ppu = newPpu()
        val seen = mutableSetOf<Frame>()
        val queue = ConcurrentLinkedQueue<Frame>()
        driveFrames(ppu, targetFrames = 10) { queue.add(it) }
        while (queue.isNotEmpty()) seen.add(queue.poll())

        assertThat(
            "expected exactly two distinct Frame buffers (the double-buffer pool), got ${seen.size}",
            seen.size, equalTo(2)
        )
    }

    @Test
    fun `consecutive frames pass different frame buffer references`() {
        val ppu = newPpu()
        val queue = ConcurrentLinkedQueue<Frame>()
        driveFrames(ppu, targetFrames = 8) { queue.add(it) }
        val captured = generateSequence { queue.poll() }.toList()

        for (i in 1 until captured.size) {
            assertThat(
                "frames $i and ${i - 1} must use different Frame buffers (swap should happen every endFrame)",
                captured[i] === captured[i - 1],
                equalTo(false)
            )
        }
    }

    @Test
    fun `producer actually produces frames`() {
        val ppu = newPpu()
        var count = 0
        val done = CountDownLatch(3)
        ppu.addFrameListener(object : FrameListener {
            override fun frameUpdated(frame: Frame) {
                count++
                done.countDown()
            }
        })
        val t = Thread {
            while (done.count > 0) ppu.tick()
        }.also { it.isDaemon = true }
        t.start()
        check(done.await(5, TimeUnit.SECONDS)) { "PPU did not produce 3 frames" }
        assertThat(count, greaterThanOrEqualTo(3))
    }
}
