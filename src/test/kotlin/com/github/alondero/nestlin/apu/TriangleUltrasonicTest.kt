package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.toSignedByte
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TriangleUltrasonicTest {

    private fun newChannelAtStep(step: Int): TriangleChannel {
        val ch = TriangleChannel()
        ch.isEnabled = true
        ch.write400B(0xF8.toByte())
        ch.timerPeriod = 1
        ch.timerCounter = 1
        ch.linearCounter = 1
        ch.linearCounterReloadFlag = false
        ch.sequenceStep = step
        return ch
    }

    @Test
    fun `triangle ultrasonic at sequenceStep 0 emits peak 15 not constant 7`() {
        val ch = newChannelAtStep(step = 0)
        assertEquals(15, ch.output())
    }

    @Test
    fun `triangle ultrasonic at sequenceStep 15 emits zero-cross 0 not constant 7`() {
        val ch = newChannelAtStep(step = 15)
        assertEquals(0, ch.output())
    }

    @Test
    fun `triangle ultrasonic at sequenceStep 31 emits peak 15 not constant 7`() {
        val ch = newChannelAtStep(step = 31)
        assertEquals(15, ch.output())
    }

    @Test
    fun `triangle ultrasonic at sequenceStep 8 still emits natural 7`() {
        val ch = newChannelAtStep(step = 8)
        assertEquals(7, ch.output())
    }
}
