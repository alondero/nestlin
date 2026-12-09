package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.cpu.opcode.Branch
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Issue11PageBoundaryFlagConsumedTest {

    private fun freshCpu() = Cpu(Memory.createWithApu().first).apply {
            reset()
            finishExecution()
        }

    @Test
    fun branchConsumesPageBoundaryFlagWhenSetExternally() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x10FD.toSignedShort()
        cpu.memory[0x10FD] = 0x90.toSignedByte()
        cpu.memory[0x10FE] = 0x00.toSignedByte()
        cpu.processorStatus.carry = false

        cpu.pageBoundaryFlag = true
        val branch = Branch({ !it.processorStatus.carry }, "BCC")
        branch.evaluate(cpu)

        assertThat(cpu.workCyclesLeft, equalTo(4))
        assertThat(cpu.pageBoundaryFlag, equalTo(true))
    }

    @Test
    fun branchNotPageCrossedNoFlagKeepsThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x10FD.toSignedShort()
        cpu.memory[0x10FD] = 0x90.toSignedByte()
        cpu.memory[0x10FE] = 0x00.toSignedByte()
        cpu.processorStatus.carry = false

        val branch = Branch({ !it.processorStatus.carry }, "BCC")
        branch.evaluate(cpu)

        assertThat(cpu.workCyclesLeft, equalTo(3))
        assertThat(cpu.pageBoundaryFlag, equalTo(false))
    }

    @Test
    fun branchPageCrossedInternallySetsFourCyclesAndFlag() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x10FD.toSignedShort()
        cpu.memory[0x10FD] = 0x90.toSignedByte()
        cpu.memory[0x10FE] = 0x01.toSignedByte()
        cpu.processorStatus.carry = false

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
        assertThat(cpu.cycleCount, equalTo(4))
        assertThat(cpu.registers.programCounter, equalTo(0x1100.toSignedShort()))
        assertThat(cpu.pageBoundaryFlag, equalTo(true))
    }

    @Test
    fun branchTakenSamePageNoFlagThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x10FD.toSignedShort()
        cpu.memory[0x10FD] = 0x90.toSignedByte()
        cpu.memory[0x10FE] = 0x00.toSignedByte()
        cpu.processorStatus.carry = false

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
        assertThat(cpu.cycleCount, equalTo(3))
        assertThat(cpu.registers.programCounter, equalTo(0x10FF.toSignedShort()))
        assertThat(cpu.pageBoundaryFlag, equalTo(false))
    }

    @Test
    fun branchNotTakenTwoCyclesNoFlagChange() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x10FD.toSignedShort()
        cpu.memory[0x10FD] = 0x90.toSignedByte()
        cpu.memory[0x10FE] = 0x01.toSignedByte()
        cpu.processorStatus.carry = true

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
        assertThat(cpu.registers.programCounter, equalTo(0x10FF.toSignedShort()))
        assertThat(cpu.pageBoundaryFlag, equalTo(false))
    }
}
