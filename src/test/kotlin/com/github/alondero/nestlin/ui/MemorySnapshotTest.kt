package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class MemorySnapshotTest {

    @Test
    fun `diff reports UNCHANGED for identical byte arrays`() {
        val prev = byteArrayOf(0x10, 0x20, 0x30)
        val curr = byteArrayOf(0x10, 0x20, 0x30)

        val snap = MemorySnapshot.diff(prev, curr)

        assertThat(snap.directions.toList(), equalTo(listOf(
            Direction.UNCHANGED,
            Direction.UNCHANGED,
            Direction.UNCHANGED,
        )))
    }

    @Test
    fun `diff reports UP when a byte strictly increases`() {
        val prev = byteArrayOf(0x10, 0x20, 0x30)
        val curr = byteArrayOf(0x10, 0x30, 0x30)

        val snap = MemorySnapshot.diff(prev, curr)

        assertThat(snap.directions[0], equalTo(Direction.UNCHANGED))
        assertThat(snap.directions[1], equalTo(Direction.UP))
        assertThat(snap.directions[2], equalTo(Direction.UNCHANGED))
    }

    @Test
    fun `diff reports DOWN when a byte strictly decreases`() {
        val prev = byteArrayOf(0x10, 0x20, 0x30)
        val curr = byteArrayOf(0x10, 0x10, 0x30)

        val snap = MemorySnapshot.diff(prev, curr)

        assertThat(snap.directions[0], equalTo(Direction.UNCHANGED))
        assertThat(snap.directions[1], equalTo(Direction.DOWN))
        assertThat(snap.directions[2], equalTo(Direction.UNCHANGED))
    }

    @Test
    fun `diff treats 0x00 to 0xFF as UP - unsigned wraparound in the increasing direction`() {
        val prev = byteArrayOf(0x00)
        val curr = byteArrayOf(0xFF.toByte())

        val snap = MemorySnapshot.diff(prev, curr)

        assertThat(snap.directions[0], equalTo(Direction.UP))
    }

    @Test
    fun `diff treats 0xFF to 0x00 as DOWN - unsigned wraparound in the decreasing direction`() {
        val prev = byteArrayOf(0xFF.toByte())
        val curr = byteArrayOf(0x00)

        val snap = MemorySnapshot.diff(prev, curr)

        assertThat(snap.directions[0], equalTo(Direction.DOWN))
    }

    @Test
    fun `diff on empty arrays yields an empty snapshot`() {
        val snap = MemorySnapshot.diff(byteArrayOf(), byteArrayOf())

        assertThat(snap.bytes.size, equalTo(0))
        assertThat(snap.directions.size, equalTo(0))
    }

    @Test
    fun `diff throws when array sizes do not match`() {
        val prev = byteArrayOf(0x10, 0x20)
        val curr = byteArrayOf(0x10, 0x20, 0x30)

        assertThrowsWithMessage<IllegalArgumentException>("size") {
            MemorySnapshot.diff(prev, curr)
        }
    }

    @Test
    fun `directionAt returns UNCHANGED for out-of-range indices`() {
        val snap = MemorySnapshot.diff(byteArrayOf(0x00), byteArrayOf(0x01))

        assertThat(snap.directionAt(0), equalTo(Direction.UP))
        assertThat(snap.directionAt(99), equalTo(Direction.UNCHANGED))
    }

    @Test
    fun `allChanged produces a snapshot where every cell is marked UP`() {
        val bytes = byteArrayOf(0x10, 0x20, 0x30, 0x40)

        val snap = MemorySnapshot.allChanged(bytes)

        assertThat(snap.bytes.toList(), equalTo(bytes.toList()))
        assertThat(snap.directions.toList(), equalTo(listOf(
            Direction.UP,
            Direction.UP,
            Direction.UP,
            Direction.UP,
        )))
    }
}
