package com.github.alondero.nestlin.perf

import com.github.alondero.nestlin.Region
import com.sun.management.ThreadMXBean
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory

@Tag("performance")
class RewindAllocationTest {
    @Test
    fun `warmed full rewind ring captures with bounded allocation`() {
        val bean = ManagementFactory.getThreadMXBean() as? ThreadMXBean
            ?: error("Performance allocation tests require com.sun.management.ThreadMXBean")
        check(bean.isThreadAllocatedMemorySupported) {
            "Performance allocation tests require JVM thread allocation measurement"
        }
        bean.isThreadAllocatedMemoryEnabled = true
        val emu = RenderingWorkload.create(Region.NTSC, render = false, rewind = true)
        repeat(650) { RenderingWorkload.runFrame(emu) }
        val threadId = Thread.currentThread().threadId()
        var allocatedBytes = 0L
        repeat(30) {
            val before = bean.getThreadAllocatedBytes(threadId)
            RenderingWorkload.runFrame(emu)
            allocatedBytes += bean.getThreadAllocatedBytes(threadId) - before
        }
        val bytesPerFrame = allocatedBytes / 30
        assertTrue(bytesPerFrame < 4 * 1024, "rewind allocated $bytesPerFrame bytes/frame after the ring warmed; budget is 4 KiB")
    }
}
