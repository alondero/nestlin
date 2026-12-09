package com.github.alondero.nestlin.gamepak

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class MapperStateSnapshotTest {

    private fun snapshot(
        chrRam: ByteArray? = null,
        prgRam: ByteArray? = null
    ) = MapperStateSnapshot(
        mapperId = 1,
        type = "TEST",
        banks = mapOf("prg" to 0),
        registers = mapOf("ctrl" to 0),
        irqState = null,
        chrRam = chrRam,
        prgRam = prgRam
    )


    @Test
    fun `snapshots with identical chrRam contents are equal`() {
        val a = snapshot(chrRam = byteArrayOf(0, 1, 2))
        val b = snapshot(chrRam = byteArrayOf(0, 1, 2))
        assertThat(a == b, equalTo(true))
        assertThat(a.hashCode() == b.hashCode(), equalTo(true))
    }

    @Test
    fun `snapshots differing by a single chrRam byte are not equal`() {
        val a = snapshot(chrRam = byteArrayOf(0, 1, 2))
        val b = snapshot(chrRam = byteArrayOf(0, 1, 3))
        assertThat(a == b, equalTo(false))
    }

    @Test
    fun `one null and one non-null chrRam are not equal`() {
        val a = snapshot(chrRam = byteArrayOf(0, 1, 2))
        val b = snapshot(chrRam = null)
        assertThat(a == b, equalTo(false))
        assertThat(b == a, equalTo(false))
    }


    @Test
    fun `snapshots with identical prgRam contents are equal`() {
        val a = snapshot(prgRam = byteArrayOf(9, 8, 7))
        val b = snapshot(prgRam = byteArrayOf(9, 8, 7))
        assertThat(a == b, equalTo(true))
        assertThat(a.hashCode() == b.hashCode(), equalTo(true))
    }

    @Test
    fun `snapshots differing by a single prgRam byte are not equal`() {
        val a = snapshot(prgRam = byteArrayOf(9, 8, 7))
        val b = snapshot(prgRam = byteArrayOf(9, 8, 6))
        assertThat(a == b, equalTo(false))
    }

    @Test
    fun `one null and one non-null prgRam are not equal`() {
        val a = snapshot(prgRam = byteArrayOf(9, 8, 7))
        val b = snapshot(prgRam = null)
        assertThat(a == b, equalTo(false))
        assertThat(b == a, equalTo(false))
    }


    @Test
    fun `snapshots with both RAM fields null are equal`() {
        assertThat(snapshot() == snapshot(), equalTo(true))
        assertThat(snapshot().hashCode() == snapshot().hashCode(), equalTo(true))
    }


    @Test
    fun `snapshots differing only by banks are not equal`() {
        val a = snapshot(chrRam = byteArrayOf(0, 1, 2))
        val b = MapperStateSnapshot(
            mapperId = 1, type = "TEST",
            banks = mapOf("prg" to 1),
            registers = mapOf("ctrl" to 0), irqState = null,
            chrRam = byteArrayOf(0, 1, 2), prgRam = null
        )
        assertThat(a == b, equalTo(false))
    }
}
