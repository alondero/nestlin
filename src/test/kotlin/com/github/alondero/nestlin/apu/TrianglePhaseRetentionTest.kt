package com.github.alondero.nestlin.apu

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TrianglePhaseRetentionTest {

    private val triangleSequence = intArrayOf(
        15, 14, 13, 12, 11, 10,  9,  8,  7,  6,  5,  4,  3,  2,  1,  0,
         0,  1,  2,  3,  4,  5,  6,  7,  8,  9, 10, 11, 12, 13, 14, 15
    )

    private fun newChannelWithLengthCounterAtZero(
        step: Int,
        linearValue: Int
    ): TriangleChannel {
        val ch = TriangleChannel()
        ch.isEnabled = true
        ch.write400B(0xF8.toByte())
        repeat(30) { ch.clockLength() }
        assertEquals(0, ch.getLengthCounterValue(), "test setup: length counter")
        ch.timerPeriod = 1
        ch.timerCounter = 1
        ch.linearCounter = linearValue
        ch.linearCounterReloadFlag = false
        ch.sequenceStep = step
        return ch
    }

    private fun newChannelWithLinearCounterAtZero(
        step: Int
    ): TriangleChannel {
        val ch = TriangleChannel()
        ch.isEnabled = true
        ch.write400B(0xF8.toByte())
        assertEquals(30, ch.getLengthCounterValue(), "test setup: length counter")
        ch.timerPeriod = 1
        ch.timerCounter = 1
        ch.linearCounter = 0
        ch.linearCounterReloadFlag = false
        ch.sequenceStep = step
        return ch
    }

    @Test
    fun `output retains phase when length counter is zero and linear counter is nonzero`() {
        val ch = newChannelWithLengthCounterAtZero(step = 5, linearValue = 1)
        assertEquals(triangleSequence[5], ch.output())
    }

    @Test
    fun `output retains phase when linear counter is zero and length counter is nonzero`() {
        val ch = newChannelWithLinearCounterAtZero(step = 12)
        assertEquals(triangleSequence[12], ch.output())
    }

    @Test
    fun `output retains phase when both length and linear counter are zero`() {
        val ch = newChannelWithLengthCounterAtZero(step = 28, linearValue = 0)
        assertEquals(triangleSequence[28], ch.output())
    }

    @Test
    fun `output retains phase at sequenceStep zero (peak 15)`() {
        val ch = newChannelWithLengthCounterAtZero(step = 0, linearValue = 0)
        assertEquals(15, ch.output())
    }

    @Test
    fun `output retains phase at sequenceStep 15 (first trough)`() {
        val ch = newChannelWithLengthCounterAtZero(step = 15, linearValue = 0)
        assertEquals(0, ch.output())
    }

    @Test
    fun `output retains phase at sequenceStep 31 (second peak 15)`() {
        val ch = newChannelWithLengthCounterAtZero(step = 31, linearValue = 0)
        assertEquals(15, ch.output())
    }

    @Test
    fun `disabled channel still outputs zero regardless of phase`() {
        val ch = TriangleChannel()
        ch.isEnabled = false
        ch.sequenceStep = 0
        ch.timerPeriod = 1
        ch.timerCounter = 1
        assertEquals(0, ch.output())
    }
}