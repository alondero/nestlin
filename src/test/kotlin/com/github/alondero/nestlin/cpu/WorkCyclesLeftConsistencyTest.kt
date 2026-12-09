package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.testutil.FakeInterruptController
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class WorkCyclesLeftConsistencyTest {

    private fun freshCpu() = Cpu(Memory.createWithApu().first).apply {
        reset()
        finishExecution()
    }

    @Test
    fun nopImpliedSetsTwoCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xEA.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
    }

    @Test
    fun brkSetsSevenCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x00.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x80.toSignedByte()
        cpu.memory[0xFFFE] = 0x00.toSignedByte()
        cpu.memory[0xFFFF] = 0x00.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(6))
        cpu.finishExecution()
    }

    @Test
    fun ldaImmediateSetsTwoCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xA9.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
    }

    @Test
    fun jsrSetsSixCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x20.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x80.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(5))
        cpu.finishExecution()
    }

    @Test
    fun rtsSetsSixCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x60.toSignedByte()
        cpu.registers.stackPointer = 0xFE.toSignedByte()
        cpu.memory[0x01FF] = 0x00.toSignedByte()
        cpu.memory[0x0100] = 0x80.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(5))
        cpu.finishExecution()
    }

    @Test
    fun clcImpliedSetsTwoCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x18.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
    }

    @Test
    fun nmiDispatchSetsSevenCycles() {
        val fakeController = FakeInterruptController()
        val cpu = Cpu(Memory.createWithApu().first, fakeController).apply {
            reset()
            finishExecution()
        }
        cpu.memory[0xFFFA] = 0x00.toSignedByte()
        cpu.memory[0xFFFB] = 0x00.toSignedByte()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xEA.toSignedByte()

        fakeController.armNmi()
        repeat(3) { cpu.tick() }

        assertThat(cpu.workCyclesLeft, equalTo(6))
        cpu.finishExecution()
    }

    @Test
    fun bccBranchNotTakenSetsTwoCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x90.toSignedByte()
        cpu.memory[0x0001] = 0x0E.toSignedByte()
        cpu.processorStatus.carry = true

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
        assertThat(cpu.registers.programCounter, equalTo(0x0002.toSignedShort()))
    }

    @Test
    fun bccBranchTakenSetsThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x90.toSignedByte()
        cpu.memory[0x0001] = 0x0E.toSignedByte()
        cpu.processorStatus.carry = false

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
        assertThat(cpu.cycleCount, equalTo(3))
        assertThat(cpu.registers.programCounter, equalTo(0x0010.toSignedShort()))
    }

    @Test
    fun bccBranchTakenAcrossPageBoundarySetsFourCycles() {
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
    fun adcZeroPageSetsThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x65.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.memory[0x0042] = 0x10.toSignedByte()
        cpu.registers.accumulator = 0x01.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(2))
        cpu.finishExecution()
    }

    @Test
    fun adcAbsoluteSetsFourCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x6D.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x02.toSignedByte()
        cpu.memory[0x0200] = 0x10.toSignedByte()
        cpu.registers.accumulator = 0x01.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(3))
        cpu.finishExecution()
    }

    @Test
    fun sbcZeroPageSetsThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xE5.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.memory[0x0042] = 0x10.toSignedByte()
        cpu.registers.accumulator = 0x20.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(2))
        cpu.finishExecution()
    }

    @Test
    fun ldaZeroPageSetsThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xA5.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.memory[0x0042] = 0x55.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(2))
        cpu.finishExecution()
        assertThat(cpu.registers.accumulator, equalTo(0x55.toSignedByte()))
    }

    @Test
    fun ldaAbsoluteSetsFourCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xAD.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x02.toSignedByte()
        cpu.memory[0x0200] = 0xAA.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(3))
        cpu.finishExecution()
    }

    @Test
    fun ldaIndirectXSetsSixCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xA1.toSignedByte()
        cpu.memory[0x0001] = 0x20.toSignedByte()
        cpu.registers.indexX = 0x04.toSignedByte()
        cpu.memory[0x0024] = 0x00.toSignedByte()
        cpu.memory[0x0025] = 0x02.toSignedByte()
        cpu.memory[0x0200] = 0x77.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(5))
        cpu.finishExecution()
        assertThat(cpu.registers.accumulator, equalTo(0x77.toSignedByte()))
    }

    @Test
    fun staZeroPageSetsThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x85.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.registers.accumulator = 0xAB.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(2))
        cpu.finishExecution()
        assertThat(cpu.memory[0x0042], equalTo(0xAB.toSignedByte()))
    }

    @Test
    fun staIndirectYSetsSixCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x91.toSignedByte()
        cpu.memory[0x0001] = 0x20.toSignedByte()
        cpu.memory[0x0020] = 0x00.toSignedByte()
        cpu.memory[0x0021] = 0x02.toSignedByte()
        cpu.registers.indexY = 0x04.toSignedByte()
        cpu.registers.accumulator = 0xCD.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(5))
        cpu.finishExecution()
        assertThat(cpu.memory[0x0204], equalTo(0xCD.toSignedByte()))
    }

    @Test
    fun andZeroPageSetsThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x25.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.memory[0x0042] = 0x0F.toSignedByte()
        cpu.registers.accumulator = 0xFF.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(2))
        cpu.finishExecution()
        assertThat(cpu.registers.accumulator, equalTo(0x0F.toSignedByte()))
    }

    @Test
    fun eorImmediateSetsTwoCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x49.toSignedByte()
        cpu.memory[0x0001] = 0xFF.toSignedByte()
        cpu.registers.accumulator = 0x0F.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
        assertThat(cpu.registers.accumulator, equalTo(0xF0.toSignedByte()))
    }

    @Test
    fun cmpZeroPageSetsThreeCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xC5.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.memory[0x0042] = 0x10.toSignedByte()
        cpu.registers.accumulator = 0x10.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(2))
        cpu.finishExecution()
        assertThat(cpu.processorStatus.zero, equalTo(true))
        assertThat(cpu.processorStatus.carry, equalTo(true))
    }

    @Test
    fun cpyImmediateSetsTwoCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xC0.toSignedByte()
        cpu.memory[0x0001] = 0x05.toSignedByte()
        cpu.registers.indexY = 0x10.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(1))
        cpu.finishExecution()
    }

    @Test
    fun aslZeroPageSetsFiveCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x06.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.memory[0x0042] = 0x40.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(4))
        cpu.finishExecution()
        assertThat(cpu.memory[0x0042], equalTo(0x80.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(false))
    }

    @Test
    fun lsrAbsoluteSetsSixCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x4E.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x02.toSignedByte()
        cpu.memory[0x0200] = 0x01.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(5))
        cpu.finishExecution()
        assertThat(cpu.memory[0x0200], equalTo(0x00.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(true))
    }

    @Test
    fun rolZeroPageXSetsSixCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x36.toSignedByte()
        cpu.memory[0x0001] = 0x40.toSignedByte()
        cpu.registers.indexX = 0x02.toSignedByte()
        cpu.memory[0x0042] = 0x80.toSignedByte()
        cpu.processorStatus.carry = true

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(5))
        cpu.finishExecution()
        assertThat(cpu.memory[0x0042], equalTo(0x01.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(true))
    }

    @Test
    fun rorAbsoluteXSetsSevenCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x7E.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x02.toSignedByte()
        cpu.registers.indexX = 0x04.toSignedByte()
        cpu.memory[0x0204] = 0x01.toSignedByte()
        cpu.processorStatus.carry = true

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(6))
        cpu.finishExecution()
        assertThat(cpu.memory[0x0204], equalTo(0x80.toSignedByte()))
        assertThat(cpu.processorStatus.carry, equalTo(true))
    }

    @Test
    fun incZeroPageSetsFiveCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xE6.toSignedByte()
        cpu.memory[0x0001] = 0x42.toSignedByte()
        cpu.memory[0x0042] = 0x0F.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(4))
        cpu.finishExecution()
        assertThat(cpu.memory[0x0042], equalTo(0x10.toSignedByte()))
    }

    @Test
    fun decAbsoluteXSetsSevenCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0xDE.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x02.toSignedByte()
        cpu.registers.indexX = 0x04.toSignedByte()
        cpu.memory[0x0204] = 0x10.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(6))
        cpu.finishExecution()
        assertThat(cpu.memory[0x0204], equalTo(0x0F.toSignedByte()))
    }

    @Test
    fun bitAbsoluteSetsFourCycles() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x2C.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0x0002] = 0x02.toSignedByte()
        cpu.memory[0x0200] = 0xC0.toSignedByte()
        cpu.registers.accumulator = 0x00.toSignedByte()

        cpu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(3))
        cpu.finishExecution()
        assertThat(cpu.processorStatus.zero, equalTo(true))
        assertThat(cpu.processorStatus.overflow, equalTo(true))
        assertThat(cpu.processorStatus.negative, equalTo(true))
    }
}
