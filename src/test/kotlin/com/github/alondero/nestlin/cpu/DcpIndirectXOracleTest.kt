package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class DcpIndirectXOracleTest {

    @ParameterizedTest(name = "A={0}, memory={1} -> memory={2}, C={3}, Z={4}, N={5}")
    @CsvSource(
        "40, EB, EA, false, false, false",
        "FF, 00, FF, true, true, false",
        "F0, 37, 36, true, false, true",
    )
    fun `nestest C3 oracle cases preserve A and produce DCP memory flags and cycles`(
        accumulatorHex: String,
        initialMemoryHex: String,
        expectedMemoryHex: String,
        expectedCarry: Boolean,
        expectedZero: Boolean,
        expectedNegative: Boolean,
    ) {
        val cpu = Cpu(Memory.createWithApu().first).apply {
            reset()
            finishExecution()
        }
        cpu.registers.programCounter = 0x0200.toSignedShort()
        cpu.registers.accumulator = accumulatorHex.toInt(16).toSignedByte()
        cpu.registers.indexX = 2
        cpu.memory[0x0200] = 0xC3.toSignedByte()
        cpu.memory[0x0201] = 0x45.toSignedByte()
        cpu.memory[0x0047] = 0x47
        cpu.memory[0x0048] = 0x06
        cpu.memory[0x0647] = initialMemoryHex.toInt(16).toSignedByte()
        val initialCycles = cpu.cycleCount

        cpu.executeNext()

        assertThat(cpu.cycleCount - initialCycles, equalTo(8))
        assertThat(cpu.registers.accumulator, equalTo(accumulatorHex.toInt(16).toSignedByte()))
        assertThat(cpu.memory[0x0647], equalTo(expectedMemoryHex.toInt(16).toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(expectedCarry))
        assertThat(cpu.processorStatus.zero, equalTo(expectedZero))
        assertThat(cpu.processorStatus.negative, equalTo(expectedNegative))
    }
}
