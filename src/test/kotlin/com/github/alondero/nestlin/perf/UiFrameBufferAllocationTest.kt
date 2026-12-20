package com.github.alondero.nestlin.perf

import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ui.RgbFrameBuffer
import com.sun.management.ThreadMXBean
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory

@Tag("performance")
class UiFrameBufferAllocationTest {
    @Test
    fun `warmed frame conversion is allocation free`() {
        val bean = ManagementFactory.getThreadMXBean() as? ThreadMXBean
            ?: error("Performance allocation tests require com.sun.management.ThreadMXBean")
        check(bean.isThreadAllocatedMemorySupported) {
            "Performance allocation tests require JVM thread allocation measurement"
        }
        bean.isThreadAllocatedMemoryEnabled = true
        val frames = RgbFrameBuffer()
        val frame = Frame()
        frame.scanlines.forEach { it.fill(0x808080) }
        repeat(100) { frames.writeFrame(frame) }

        val threadId = Thread.currentThread().threadId()
        val before = bean.getThreadAllocatedBytes(threadId)
        repeat(30) { frames.writeFrame(frame) }
        val allocated = bean.getThreadAllocatedBytes(threadId) - before

        assertTrue(allocated < 128, "frame conversion allocated $allocated bytes across 30 frames")
    }
}
