package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.testutil.FakeInterruptController
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Issue207QuirkFixesTest {

    private fun freshCpu() = Cpu(Memory.createWithApu().first).apply {
            reset()
            finishExecution()
        }


    @Test
    fun laxLoadsBothRegisters() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xA7.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.memory[0x0042] = 0xAB.toSignedByte()
        cpu.registers.accumulator = 0x00.toSignedByte()
        cpu.registers.indexX = 0x55.toSignedByte()

        cpu.executeNext()
        assertThat(cpu.registers.accumulator, equalTo(0xAB.toSignedByte()))
        assertThat(cpu.registers.indexX, equalTo(0xAB.toSignedByte()))
        assertThat(cpu.processorStatus.negative, equalTo(true))
        assertThat(cpu.processorStatus.zero, equalTo(false))
    }


    @Test
    fun saxStoresAAndX() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x87.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.registers.accumulator = 0xF0.toSignedByte()
        cpu.registers.indexX = 0x0F.toSignedByte()

        cpu.executeNext()
        assertThat(cpu.memory[0x0042], equalTo(0x00.toSignedByte()))
    }


    @Test
    fun jmpIndirectUsesFiveCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x6C.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x02.toSignedByte()
        cpu.memory[0x0200] = 0x34.toSignedByte()
        cpu.memory[0x0201] = 0x12.toSignedByte()

        cpu.executeNext()

        assertThat(cpu.registers.programCounter, equalTo(0x1234.toSignedShort()))
    }


    @Test
    fun ahxPreservesHighBits() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x9F.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x05.toSignedByte()
        cpu.registers.accumulator = 0xF0.toSignedByte()
        cpu.registers.indexX = 0xF0.toSignedByte()
        cpu.registers.indexY = 0x00.toSignedByte()

        cpu.executeNext()

        assertThat(cpu.memory[0x0500], equalTo(0xF0.toSignedByte()))
    }


    @Test
    fun opcode9bIsTasNotXaa() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x9B.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x05.toSignedByte()
        cpu.registers.accumulator = 0x42.toSignedByte()
        cpu.registers.indexY = 0x00.toSignedByte()
        cpu.registers.stackPointer = 0x00.toSignedByte()

        cpu.executeNext()

        assertThat(cpu.registers.stackPointer, equalTo(0x42.toSignedByte()))
        assertThat(cpu.registers.accumulator, equalTo(0x42.toSignedByte()))
    }


    @Test
    fun opcodeE3IsIscIndirectX() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xE3.toSignedByte()
        cpu.memory[0x0001] = 0x40.toSignedByte()
        cpu.registers.indexX = 0x02.toSignedByte()
        cpu.memory[0x0042] = 0x40.toSignedByte()
        cpu.memory[0x0043] = 0x02.toSignedByte()
        cpu.memory[0x0240] = 0x05.toSignedByte()
        cpu.registers.accumulator = 0x10.toSignedByte()
        cpu.processorStatus.carry = true

        cpu.executeNext()

        assertThat(cpu.memory[0x0240], equalTo(0x06.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(true))
        assertThat(cpu.registers.accumulator, equalTo(0x0A.toSignedByte()))
    }


    @Test
    fun shyShxAreRegistered() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x9C.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x05.toSignedByte()
        cpu.registers.indexX = 0x00.toSignedByte()
        cpu.registers.indexY = 0xF0.toSignedByte()

        cpu.executeNext()

        assertThat(cpu.memory[0x0500], equalTo(0x00.toSignedByte()))
    }


    @Test
    fun kilHaltsTheCpu() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x02.toSignedByte()
        cpu.memory[0x0001] = 0xEA.toSignedByte()

        cpu.executeNext()

        assertThat(cpu.idle, equalTo(true))
        assertThat(cpu.workCyclesLeft, equalTo(0))
    }

    @Test
    fun kilLetsNmiWakeTheCpu() {
        val fakeController = FakeInterruptController()
        val cpu = Cpu(Memory.createWithApu().first, fakeController).apply {
            reset()
            finishExecution()
        }
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x02.toSignedByte()

        fakeController.armNmi()

        cpu.executeNext()
        assertThat(cpu.idle, equalTo(true))
        assertThat(cpu.nmiCount, equalTo(0))

        cpu.executeNext()
        assertThat(cpu.nmiCount, equalTo(1))
        assertThat(cpu.workCyclesLeft, equalTo(0))
        assertThat(cpu.idle, equalTo(false))
    }


    @Test
    fun absoluteAddressWrapsAtFFFF() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0100.toSignedShort()
        cpu.memory[0x0100] = 0x9D.toSignedByte()
        cpu.memory[0x0101] = 0xFF.toSignedByte()
        cpu.memory[0x0102] = 0xFF.toSignedByte()
        cpu.registers.indexX = 0x01.toSignedByte()
        cpu.registers.accumulator = 0xAB.toSignedByte()

        cpu.memory[0x0000] = 0x55.toSignedByte()

        cpu.executeNext()

        assertThat(cpu.memory[0x0000], equalTo(0xAB.toSignedByte()))
    }
}
