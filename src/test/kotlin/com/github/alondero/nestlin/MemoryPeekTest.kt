package com.github.alondero.nestlin

import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class MemoryPeekTest {

    @Test
    fun `peek returns backing RAM value including mirrors`() {
        val memory = Memory()
        memory[0x0005] = 0x42

        assertThat(memory.peek(0x0005), equalTo(0x42.toByte()))
        assertThat(memory.peek(0x0805), equalTo(0x42.toByte()))
        assertThat(memory.peek(0x1805), equalTo(0x42.toByte()))
    }

    @Test
    fun `peek of PPU status does not clear vblank`() {
        val memory = Memory()
        memory.ppuAddressedMemory.setVBlank()

        val peeked = memory.peek(0x2002)

        assertThat(peeked.toInt() and 0x80, equalTo(0x80))
        assertThat(memory.ppuAddressedMemory.status.vBlankStarted(), equalTo(true))
        assertThat(memory.peek(0x3FFA).toInt() and 0x80, equalTo(0x80))
    }

    @Test
    fun `peek does not update the data bus`() {
        val (memory, _) = Memory.createWithApu()
        memory[0x0005] = 0x42
        memory.dataBus = 0x7E

        memory.peek(0x0005)
        memory.peek(0x2002)
        memory.peek(0x4016)
        memory.peek(0x4015)

        assertThat(memory.dataBus, equalTo(0x7E.toByte()))
    }

    @Test
    fun `peek of cartridge space matches the mapper read`() {
        val (memory, _) = Memory.createWithApu()
        memory.readCartridge(testGamePak { mapper = 0; prgKb = 16; chrKb = 8 })
        val mapper = memory.mapper!!

        for (addr in listOf(0x8000, 0xA000, 0xC000, 0xFFFC, 0xFFFF)) {
            assertThat(memory.peek(addr), equalTo(mapper.cpuRead(addr)))
        }
    }

    @Test
    fun `peek of cartridge space returns 0 when no ROM is loaded`() {
        val memory = Memory()
        assertThat(memory.peek(0x8000), equalTo(0.toByte()))
    }
}
