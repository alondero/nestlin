package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.ui.FrameListener
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PpuMulticastListenerTest {

    private fun newPpu(): Ppu = Ppu(Memory()).apply { region = Region.NTSC }

    @Test
    fun `multiple frame listeners all fire at end of frame`() {
        val ppu = newPpu()
        var aCount = 0
        var bCount = 0
        val a = object : FrameListener { override fun frameUpdated(frame: Frame) { aCount++ } }
        val b = object : FrameListener { override fun frameUpdated(frame: Frame) { bCount++ } }

        ppu.addFrameListener(a)
        ppu.addFrameListener(b)
        driveOneFrame(ppu)

        assertEquals(1, aCount, "first listener fired")
        assertEquals(1, bCount, "second listener fired (multicast, not replace)")
    }

    @Test
    fun `multiple frame completion listeners all fire at end of frame`() {
        val ppu = newPpu()
        var aCount = 0
        var bCount = 0
        val a: () -> Unit = { aCount++ }
        val b: () -> Unit = { bCount++ }

        ppu.addFrameCompletionListener(a)
        ppu.addFrameCompletionListener(b)
        driveOneFrame(ppu)

        assertEquals(1, aCount, "first completion listener fired")
        assertEquals(1, bCount, "second completion listener fired")
    }

    @Test
    fun `removeFrameListener detaches only the named instance`() {
        val ppu = newPpu()
        var aCount = 0
        var bCount = 0
        val a = object : FrameListener { override fun frameUpdated(frame: Frame) { aCount++ } }
        val b = object : FrameListener { override fun frameUpdated(frame: Frame) { bCount++ } }

        ppu.addFrameListener(a)
        ppu.addFrameListener(b)
        ppu.removeFrameListener(a)
        driveOneFrame(ppu)

        assertEquals(0, aCount, "removed listener does not fire")
        assertEquals(1, bCount, "surviving listener still fires")
    }

    @Test
    fun `removeFrameCompletionListener is idempotent`() {
        val ppu = newPpu()
        val a: () -> Unit = { }
        ppu.removeFrameCompletionListener(a)
        ppu.removeFrameCompletionListener(a)
    }

    @Test
    fun `listeners fire in registration order`() {
        val ppu = newPpu()
        val order = mutableListOf<String>()
        val a = object : FrameListener { override fun frameUpdated(frame: Frame) { order.add("A") } }
        val b = object : FrameListener { override fun frameUpdated(frame: Frame) { order.add("B") } }
        val c = object : FrameListener { override fun frameUpdated(frame: Frame) { order.add("C") } }
        ppu.addFrameListener(a)
        ppu.addFrameListener(b)
        ppu.addFrameListener(c)
        driveOneFrame(ppu)
        assertEquals(listOf("A", "B", "C"), order, "listeners fire in registration order")
    }

    private fun driveOneFrame(ppu: Ppu) {
        repeat(100_000) { ppu.tick() }
    }
}
