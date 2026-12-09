package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.assertThrowsType
import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class ChrMemoryTest {

    @Test
    fun `CHR-ROM is read-only and writes are silently dropped`() {
        val rom = ByteArray(0x2000) { it.toByte() }
        val mem = ChrMemory.default(rom)

        assertThat(mem.read(0x0000), equalTo(0x00.toByte()))
        assertThat(mem.read(0x1000), equalTo(0x00.toByte()))
        assertThat(mem.read(0x1FFF), equalTo(0xFF.toByte()))

        mem.write(0x0100, 0xAB.toByte())
        assertThat(mem.read(0x0100), equalTo(0x00.toByte()))
        assertThat(rom[0x0100], equalTo(0x00.toByte()))
    }

    @Test
    fun `CHR-RAM allocates when CHR-ROM is empty and reads-then-writes round-trip`() {
        val mem = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x2000)

        assertThat(mem.read(0x1234), equalTo(0.toByte()))

        mem.write(0x1234, 0x7E.toByte())
        assertThat(mem.read(0x1234), equalTo(0x7E.toByte()))

        mem.write(0x1FFF, 0x42.toByte())
        assertThat(mem.read(0x0000), equalTo(0.toByte()))
        assertThat(mem.read(0x1FFF), equalTo(0x42.toByte()))
    }

    @Test
    fun `Mapper 19 N163 allocates 12KB CHR-RAM by passing chrRamSize = 0x3000`() {
        val mem = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x3000)

        mem.write(0x2400, 0xCD.toByte())
        assertThat(mem.read(0x2400), equalTo(0xCD.toByte()))
        assertThat(mem.read(0x2FFF), equalTo(0.toByte()))

        mem.write(0x0400, 0x99.toByte())
        assertThat(mem.read(0x0400), equalTo(0x99.toByte()))
    }

    @Test
    fun `out-of-range offset on RAM-backed memory throws IndexOutOfBoundsException`() {
        val mem = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x2000)

        assertThrowsType<IndexOutOfBoundsException> {
            mem.read(0x2000)
        }
        assertThrowsType<IndexOutOfBoundsException> {
            mem.write(0x2000, 0x01)
        }
    }

    @Test
    fun `peek returns the same byte as read`() {
        val ram = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x10)
        val rom = ChrMemory.default(ByteArray(0x10) { (0x80 + it).toByte() })

        ram.write(0x05, 0x42.toByte())
        assertThat(ram.peek(0x05), equalTo(0x42.toByte()))

        assertThat(rom.peek(0x07), equalTo(0x87.toByte()))
        assertThat(rom.read(0x07), equalTo(0x87.toByte()))
    }

    @Test
    fun `serialize round-trips CHR-RAM via DataOutput`() {
        val source = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x2000)
        source.write(0x0000, 0x11.toByte())
        source.write(0x1000, 0x22.toByte())
        source.write(0x1FFF, 0x33.toByte())

        val out = ByteArrayOutputStream()
        source.serialize(DataOutputStream(out))

        val sink = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x2000)
        sink.deserialize(DataInputStream(ByteArrayInputStream(out.toByteArray())))

        assertThat(sink.read(0x0000), equalTo(0x11.toByte()))
        assertThat(sink.read(0x1000), equalTo(0x22.toByte()))
        assertThat(sink.read(0x1FFF), equalTo(0x33.toByte()))
        assertThat(sink.read(0x0500), equalTo(0.toByte()))
    }

    @Test
    fun `serialize is a no-op when CHR-ROM is present`() {
        val mem = ChrMemory.default(ByteArray(0x2000) { it.toByte() })
        val out = ByteArrayOutputStream()
        mem.serialize(DataOutputStream(out))
        assertThat(out.size(), equalTo(0))
    }

    @Test
    fun `deserialize is a no-op when CHR-ROM is present`() {
        val mem = ChrMemory.default(ByteArray(0x2000) { it.toByte() })
        val payload = byteArrayOf(0x42, 0x42, 0x42, 0x42)
        mem.deserialize(DataInputStream(ByteArrayInputStream(payload)))
    }

    @Test
    fun `default chrRamSize parameter is 0x2000 when not specified`() {
        val mem = ChrMemory.default(chrRom = ByteArray(0))

        mem.write(0x1FFF, 0xAB.toByte())
        assertThat(mem.read(0x1FFF), equalTo(0xAB.toByte()))

        assertThrowsType<IndexOutOfBoundsException> {
            mem.read(0x2000)
        }
    }

    @Test
    fun `snapshotBytes returns null when CHR-ROM is present`() {
        val mem = ChrMemory.default(ByteArray(0x2000) { it.toByte() })
        assertThat(mem.snapshotBytes(), equalTo(null as ByteArray?))
    }

    @Test
    fun `snapshotBytes copies CHR-RAM contents at the configured size`() {
        val mem = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x2000)
        mem.write(0x0001, 0x11.toByte())
        mem.write(0x1234, 0x22.toByte())
        mem.write(0x1FFF, 0x33.toByte())

        val snap = mem.snapshotBytes()
        assertThat(snap!!.size, equalTo(0x2000))
        assertThat(snap[0x0001], equalTo(0x11.toByte()))
        assertThat(snap[0x1234], equalTo(0x22.toByte()))
        assertThat(snap[0x1FFF], equalTo(0x33.toByte()))
        assertThat(snap[0x0000], equalTo(0.toByte()))
    }

    @Test
    fun `snapshotBytes size tracks chrRamSize - Mapper 19 N163 12KB`() {
        val mem = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x3000)
        mem.write(0x2400, 0xCD.toByte())
        mem.write(0x2FFF, 0xEF.toByte())

        val snap = mem.snapshotBytes()
        assertThat(snap!!.size, equalTo(0x3000))
        assertThat(snap[0x2400], equalTo(0xCD.toByte()))
        assertThat(snap[0x2FFF], equalTo(0xEF.toByte()))
    }

    @Test
    fun `snapshotBytes returns a fresh array - mutating it does not affect backing`() {
        val mem = ChrMemory.default(chrRom = ByteArray(0), chrRamSize = 0x10)
        mem.write(0x05, 0x42.toByte())

        val snap = mem.snapshotBytes()
        snap!![0x05] = 0xFF.toByte()

        assertThat(mem.read(0x05), equalTo(0x42.toByte()))
        assertThat(snap[0x05], equalTo(0xFF.toByte()))
    }
}
