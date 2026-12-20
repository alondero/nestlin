package com.github.alondero.nestlin.log

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class LoggerTest {

    @Test
    fun `indirect JMP trace resolves the target address`() {
        val line = trace(0x6C, listOf(0x34, 0x12)) { _, memory ->
            memory[0x1234] = 0x78
            memory[0x1235] = 0x56
        }

        assertTrue(line.contains("JMP (\$1234) = 5678"), line)
    }

    @Test
    fun `indirect JMP trace wraps the high pointer byte inside the pointer page`() {
        val line = trace(0x6C, listOf(0xFF, 0x12)) { _, memory ->
            memory[0x12FF] = 0x78
            memory[0x1200] = 0x56
            memory[0x1300] = 0xAA.toSignedByte()
        }

        assertTrue(line.contains("JMP (\$12FF) = 5678"), line)
    }

    @Test
    fun `indirect X trace formats the indexed pointer effective address and value`() {
        val line = trace(0xA1, listOf(0x80)) { cpu, memory ->
            cpu.registers.indexX = 2
            memory[0x0082] = 0x34
            memory[0x0083] = 0x12
            memory[0x1234] = 0x5A
        }

        assertTrue(line.contains("LDA (\$80,X) @ 82 = 1234 = 5A"), line)
    }

    @Test
    fun `indirect Y trace formats the base pointer indexed address and value`() {
        val line = trace(0xB1, listOf(0x89)) { cpu, memory ->
            cpu.registers.indexY = 5
            memory[0x0089] = 0x34
            memory[0x008A] = 0x12
            memory[0x1239] = 0x5A
        }

        assertTrue(line.contains("LDA (\$89),Y = 1234 @ 1239 = 5A"), line)
    }

    @Test
    fun `absolute indexed traces format the base effective address and value`() {
        val xLine = trace(0xBD, listOf(0x00, 0x12)) { cpu, memory ->
            cpu.registers.indexX = 5
            memory[0x1205] = 0x5A
        }
        val yLine = trace(0xB9, listOf(0x00, 0x12)) { cpu, memory ->
            cpu.registers.indexY = 7
            memory[0x1207] = 0x5A
        }

        assertTrue(xLine.contains("LDA \$1200,X @ 1205 = 5A"), xLine)
        assertTrue(yLine.contains("LDA \$1200,Y @ 1207 = 5A"), yLine)
    }

    @Test
    fun `zero page indexed traces wrap and format the effective address and value`() {
        val xLine = trace(0xB5, listOf(0xFF)) { cpu, memory ->
            cpu.registers.indexX = 2
            memory[0x0001] = 0x5A
        }
        val yLine = trace(0xB6, listOf(0xFF)) { cpu, memory ->
            cpu.registers.indexY = 2
            memory[0x0001] = 0x5A
        }

        assertTrue(xLine.contains("LDA \$FF,X @ 01 = 5A"), xLine)
        assertTrue(yLine.contains("LDX \$FF,Y @ 01 = 5A"), yLine)
    }

    @Test
    fun `indirect JMP trace does not consume a buffered PPU data read`() {
        val memory = Memory.createWithApu().first
        trace(0x6C, listOf(0x07, 0x20), memory = memory) { _, mem ->
            mem.ppuAddressedMemory.ppuInternalMemory[0x2000] = 0x78
            mem.ppuAddressedMemory.ppuInternalMemory[0x2001] = 0x56
            mem[0x2006] = 0x20
            mem[0x2006] = 0x00
            mem[0x2007]
        }

        assertThat(memory[0x2007], equalTo(0x78.toSignedByte()))
    }

    @Test
    fun `C3 trace formats DCP indirect X with the resolved pointer and value`() {
        val line = trace(0xC3, listOf(0x45)) { cpu, memory ->
            cpu.registers.indexX = 2
            memory[0x0047] = 0x34
            memory[0x0048] = 0x12
            memory[0x1234] = 0xEB.toSignedByte()
        }

        assertTrue(line.contains("*DCP (\$45,X) @ 47 = 1234 = EB"), line)
    }

    private fun trace(
        opcode: Int,
        operands: List<Int>,
        memory: Memory = Memory.createWithApu().first,
        configure: (Cpu, Memory) -> Unit = { _, _ -> },
    ): String {
        val cpu = Cpu(memory)
        cpu.registers.programCounter = 0x0201.toSignedShort()
        memory[0x0200] = opcode.toSignedByte()
        operands.forEachIndexed { index, value -> memory[0x0201 + index] = value.toSignedByte() }
        configure(cpu, memory)

        val output = ByteArrayOutputStream()
        val originalOut = System.out
        try {
            System.setOut(PrintStream(output))
            Logger().cpuTick(0x0200.toSignedShort(), opcode, cpu)
        } finally {
            System.setOut(originalOut)
        }
        return output.toString()
    }
}
