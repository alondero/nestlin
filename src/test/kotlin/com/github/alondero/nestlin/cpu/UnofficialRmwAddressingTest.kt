package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class UnofficialRmwAddressingTest {

    private fun cpu(): Cpu = Cpu(Memory.createWithApu().first).apply {
        reset()
        finishExecution()
        registers.programCounter = 0x0000.toSignedShort()
    }

    @Test
    fun `DCP D3 uses indirect Y addressing`() {
        val cpu = cpu()
        cpu.memory[0x0000] = 0xD3.toSignedByte()
        cpu.memory[0x0001] = 0x40.toSignedByte()
        cpu.memory[0x0040] = 0x00.toSignedByte()
        cpu.memory[0x0041] = 0x02.toSignedByte()
        cpu.memory[0x0042] = 0xFF.toSignedByte()
        cpu.memory[0x0043] = 0xFF.toSignedByte()
        cpu.memory[0x0240] = 0x05.toSignedByte()
        cpu.registers.indexX = 0x02.toSignedByte()
        cpu.registers.indexY = 0x40.toSignedByte()
        cpu.registers.accumulator = 0x10.toSignedByte()

        cpu.executeNext()

        assertThat(cpu.memory[0x0240], equalTo(0x04.toSignedByte()))
        assertThat(cpu.memory[0xFFFF], equalTo(0x00.toSignedByte()))
    }

    @Test
    fun `ISC E3 uses indirect X addressing and increments before subtracting`() {
        val cpu = cpu()
        cpu.memory[0x0000] = 0xE3.toSignedByte()
        cpu.memory[0x0001] = 0x40.toSignedByte()
        cpu.memory[0x0042] = 0x40.toSignedByte()
        cpu.memory[0x0043] = 0x02.toSignedByte()
        cpu.memory[0x0240] = 0x05.toSignedByte()
        cpu.registers.indexX = 0x02.toSignedByte()
        cpu.registers.accumulator = 0x10.toSignedByte()
        cpu.processorStatus.carry = true

        cpu.executeNext()

        assertThat(cpu.memory[0x0240], equalTo(0x06.toSignedByte()))
        assertThat(cpu.registers.accumulator, equalTo(0x0A.toSignedByte()))
    }
}
