package com.github.alondero.nestlin

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class MemoryPokeTest {

    @Test
    fun `poke writes through to RAM and the game's read path sees it`() {
        val memory = Memory()

        memory.poke(0x0076, 0x09) // e.g. the lives counter from the issue

        // get() is the path the running game uses; it must observe the poked value.
        assertThat(memory[0x0076], equalTo(0x09.toByte()))
        // Internal RAM mirrors every $0800; the poke went to backing storage so the
        // mirror reflects it too.
        assertThat(memory[0x0876], equalTo(0x09.toByte()))
    }

    @Test
    fun `poke of 4014 does not trigger OAM DMA`() {
        // Factory (issue #22): keeps the Cpu construction pattern consistent with the
        // other Memory tests; the IRQ-check path on cpu.tick() now needs apu non-null.
        //
        // Issue #190: `memory.cpu = cpu` removed; Cpu.init wires
        // `memory.stallSource = this` automatically.
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)
        // Seed a recognisable page so we'd notice if a DMA copied it into OAM.
        for (i in 0 until 256) memory[0x0100 + i] = i.toSignedByte()

        memory.poke(0x4014, 0x01)

        assertThat(cpu.workCyclesLeft, equalTo(0))
        for (i in 0 until 256) {
            assertThat(
                "OAM[$i] must be untouched by a blacklisted \$4014 poke",
                memory.ppuAddressedMemory.objectAttributeMemory[i].toUnsignedInt(),
                equalTo(0)
            )
        }
    }

    @Test
    fun `poke of 4016 does not strobe the controllers`() {
        val memory = Memory()
        memory.controller1.buttons = 0xFF

        memory[0x4016] = 1
        memory[0x4016] = 0

        memory.controller1.buttons = 0x00

        memory.poke(0x4016, 1)

        assertThat(memory.controller1.read().toInt() and 1, equalTo(1))
    }

    @Test
    fun `poke of a mapper register triggers the bank switch`() {
        val (memory, _) = Memory.createWithApu()
        memory.readCartridge(testGamePak {
            mapper = 2
            prgKb = 128
            chrKb = 8
            stampPrgBanks(windowKb = 16)
        })

        memory.poke(0x8000, 0x03)

        assertThat(memory[0x8000], equalTo(0x03.toByte()))
        assertThat(memory.peek(0x8000), equalTo(0x03.toByte()))
    }
}
