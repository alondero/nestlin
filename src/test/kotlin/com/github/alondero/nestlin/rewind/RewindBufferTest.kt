package com.github.alondero.nestlin.rewind

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class RewindBufferTest {

    private fun frame(id: Int) = byteArrayOf(id.toByte())
    private fun ByteArray.id() = this[0].toInt() and 0xFF

    @Test
    fun `capacity must be positive`() {
        assertThrows(IllegalArgumentException::class.java) { RewindBuffer(0) }
        assertThrows(IllegalArgumentException::class.java) { RewindBuffer(-5) }
    }

    @Test
    fun `a fresh buffer is empty and cannot rewind`() {
        val buf = RewindBuffer(10)
        assertThat(buf.size, equalTo(0))
        assertThat(buf.canRewind, equalTo(false))
        assertNull(buf.rewind())
    }

    @Test
    fun `capture grows the buffer up to capacity`() {
        val buf = RewindBuffer(3)
        buf.capture(frame(0))
        buf.capture(frame(1))
        assertThat(buf.size, equalTo(2))
        buf.capture(frame(2))
        buf.capture(frame(3))
        assertThat(buf.size, equalTo(3))
    }

    @Test
    fun `overflow drops the oldest snapshot first`() {
        val buf = RewindBuffer(3)
        for (i in 0..5) buf.capture(frame(i))
        assertThat(buf.rewind()!!.id(), equalTo(4))
        assertThat(buf.rewind()!!.id(), equalTo(3))
        assertThat(buf.rewind()!!.id(), equalTo(3))
    }

    @Test
    fun `rewind of one step walks back one snapshot at a time`() {
        val buf = RewindBuffer(10)
        for (i in 0..4) buf.capture(frame(i))
        assertThat(buf.rewind(1)!!.id(), equalTo(3))
        assertThat(buf.rewind(1)!!.id(), equalTo(2))
        assertThat(buf.rewind(1)!!.id(), equalTo(1))
        assertThat(buf.rewind(1)!!.id(), equalTo(0))
    }

    @Test
    fun `rewind floors at the oldest snapshot and never returns null while non-empty`() {
        val buf = RewindBuffer(10)
        for (i in 0..2) buf.capture(frame(i))
        assertThat(buf.rewind(1)!!.id(), equalTo(1))
        assertThat(buf.rewind(1)!!.id(), equalTo(0))
        assertThat(buf.rewind(1)!!.id(), equalTo(0))
        assertThat(buf.canRewind, equalTo(false))
    }

    @Test
    fun `multi-step rewind skips intermediate snapshots (3x scrub)`() {
        val buf = RewindBuffer(100)
        for (i in 0..9) buf.capture(frame(i))
        assertThat(buf.rewind(3)!!.id(), equalTo(6))
        assertThat(buf.rewind(3)!!.id(), equalTo(3))
        assertThat(buf.rewind(3)!!.id(), equalTo(0))
        assertThat(buf.rewind(3)!!.id(), equalTo(0))
    }

    @Test
    fun `multi-step rewind near the floor stops at the oldest survivor`() {
        val buf = RewindBuffer(100)
        for (i in 0..3) buf.capture(frame(i))
        assertThat(buf.rewind(3)!!.id(), equalTo(0))
        assertThat(buf.size, equalTo(1))
    }

    @Test
    fun `capturing after a rewind continues the timeline from the rewound head`() {
        val buf = RewindBuffer(100)
        for (i in 0..4) buf.capture(frame(i))
        buf.rewind(1)
        buf.rewind(1)
        buf.capture(frame(99))
        assertThat(buf.size, equalTo(4))
        assertThat(buf.rewind(1)!!.id(), equalTo(2))
        assertThat(buf.rewind(1)!!.id(), equalTo(1))
    }

    @Test
    fun `clear empties the buffer`() {
        val buf = RewindBuffer(10)
        for (i in 0..4) buf.capture(frame(i))
        buf.clear()
        assertThat(buf.size, equalTo(0))
        assertThat(buf.canRewind, equalTo(false))
        assertNull(buf.rewind())
    }
}
