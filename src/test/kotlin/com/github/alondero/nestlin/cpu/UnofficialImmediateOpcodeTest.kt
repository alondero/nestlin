package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class UnofficialImmediateOpcodeTest {

    private fun cpuFor(opcode: Int, operand: Int, setup: Cpu.() -> Unit = {}): Cpu =
        Cpu(Memory.createWithApu().first).apply {
            reset()
            finishExecution()
            registers.programCounter = 0x0000.toSignedShort()
            memory[0x0000] = opcode.toSignedByte()
            memory[0x0001] = operand.toSignedByte()
            setup()
        }

    private fun execute(cpu: Cpu): Cpu {
        cpu.executeNext()
        return cpu
    }

    @Test
    fun `ANC immediate ANDs and copies bit 7 into carry`() {
        val cpu = execute(cpuFor(0x0B, 0x80) {
            registers.accumulator = 0xF0.toSignedByte()
        })

        assertThat(cpu.registers.accumulator, equalTo(0x80.toSignedByte()))
        assertThat(cpu.processorStatus.negative, equalTo(true))
        assertThat(cpu.processorStatus.zero, equalTo(false))
        assertThat(cpu.processorStatus.carry, equalTo(true))
        assertThat(cpu.registers.programCounter, equalTo(0x0002.toSignedShort()))
    }

    @Test
    fun `ANC duplicate opcode has the same behavior`() {
        val cpu = execute(cpuFor(0x2B, 0x00) {
            registers.accumulator = 0xF0.toSignedByte()
        })

        assertThat(cpu.registers.accumulator, equalTo(0x00.toSignedByte()))
        assertThat(cpu.processorStatus.zero, equalTo(true))
        assertThat(cpu.processorStatus.carry, equalTo(false))
    }

    @Test
    fun `AXS immediate subtracts from A and X without borrow`() {
        val cpu = execute(cpuFor(0xCB, 0x40) {
            registers.accumulator = 0xF0.toSignedByte()
            registers.indexX = 0x3C.toSignedByte()
        })

        assertThat(cpu.registers.indexX, equalTo(0xF0.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(false))
        assertThat(cpu.processorStatus.negative, equalTo(true))
        assertThat(cpu.processorStatus.zero, equalTo(false))
        assertThat(cpu.registers.programCounter, equalTo(0x0002.toSignedShort()))
    }

    @Test
    fun `LAX immediate loads A and X with the deterministic magic-constant policy`() {
        val cpu = execute(cpuFor(0xAB, 0x42) {
            registers.accumulator = 0x55.toSignedByte()
            registers.indexX = 0x77.toSignedByte()
        })

        assertThat(cpu.registers.accumulator, equalTo(0x42.toSignedByte()))
        assertThat(cpu.registers.indexX, equalTo(0x42.toSignedByte()))
        assertThat(cpu.processorStatus.zero, equalTo(false))
        assertThat(cpu.processorStatus.negative, equalTo(false))
        assertThat(cpu.registers.programCounter, equalTo(0x0002.toSignedShort()))
    }

    @Test
    fun `XAA immediate uses X and immediate with the deterministic magic-constant policy`() {
        val cpu = execute(cpuFor(0x8B, 0x18) {
            registers.accumulator = 0x00.toSignedByte()
            registers.indexX = 0x3C.toSignedByte()
        })

        assertThat(cpu.registers.accumulator, equalTo(0x18.toSignedByte()))
        assertThat(cpu.processorStatus.zero, equalTo(false))
        assertThat(cpu.processorStatus.negative, equalTo(false))
        assertThat(cpu.registers.programCounter, equalTo(0x0002.toSignedShort()))
    }

    @Test
    fun `EB immediate is SBC rather than a NOP`() {
        val cpu = execute(cpuFor(0xEB, 0x10) {
            registers.accumulator = 0x50.toSignedByte()
            processorStatus.carry = true
        })

        assertThat(cpu.registers.accumulator, equalTo(0x40.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(true))
        assertThat(cpu.processorStatus.zero, equalTo(false))
        assertThat(cpu.registers.programCounter, equalTo(0x0002.toSignedShort()))
    }

    @Test
    fun `ALR carry comes from bit zero before the shift`() {
        val cpu = execute(cpuFor(0x4B, 0x7F) {
            registers.accumulator = 0x81.toSignedByte()
        })

        assertThat(cpu.registers.accumulator, equalTo(0x00.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(true))
        assertThat(cpu.processorStatus.zero, equalTo(true))
    }

    @Test
    fun `ARR carry and overflow come from rotated bits six and five`() {
        val cpu = execute(cpuFor(0x6B, 0xFF) {
            registers.accumulator = 0x80.toSignedByte()
            processorStatus.carry = false
        })

        assertThat(cpu.registers.accumulator, equalTo(0x40.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(true))
        assertThat(cpu.processorStatus.overflow, equalTo(true))
    }
}
