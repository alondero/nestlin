package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.gamepak.GamePak
import com.github.alondero.nestlin.testutil.FakeInterruptController
import com.github.alondero.nestlin.testutil.testRom
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class IdleLoopTest {

    @Test
    fun branchToSelfStopsReExecutingTheInstruction() {
        val cpu = Cpu(Memory.createWithApu().first).apply {
            reset()
            finishExecution()
            registers.programCounter = 0x0000.toSignedShort()
            memory[0x0000] = 0xF0.toSignedByte()
            memory[0x0001] = 0xFE.toSignedByte()
            processorStatus.zero = true
        }

        repeat(4) { cpu.tick() }
        assertThat(cpu.idle, equalTo(true))

        val executedBeforeParking = cpu.getInstructionCount()

        repeat(1000) { cpu.tick() }

        assertThat(cpu.getInstructionCount(), equalTo(executedBeforeParking))
        assertThat(cpu.registers.programCounter, equalTo(0x0000.toSignedShort()))
    }

    @Test
    fun jumpToSelfSetsIdle() {
        val cpu = Cpu(Memory.createWithApu().first).apply {
            reset()
            finishExecution()
            registers.programCounter = 0x0200.toSignedShort()
            memory[0x0200] = 0x4C.toSignedByte()
            memory[0x0201] = 0x00.toSignedByte()
            memory[0x0202] = 0x02.toSignedByte()
        }

        cpu.executeNext()

        assertThat(cpu.idle, equalTo(true))
        assertThat(cpu.registers.programCounter, equalTo(0x0200.toSignedShort()))
    }

    @Test
    fun nmiBreaksOutOfTheIdleParkAndClearsTheFlag() {
        val fakeController = FakeInterruptController()
        val cpu = Cpu(Memory.createWithApu().first, fakeController).apply {
            currentGame = GamePak(spinLoopRom())
            reset()
            finishExecution()
        }

        repeat(6) { cpu.tick() }
        assertThat(cpu.idle, equalTo(true))

        fakeController.armNmi()

        cpu.executeNext()

        assertThat(cpu.idle, equalTo(false))
        assertThat(cpu.registers.programCounter, equalTo(0xC010.toSignedShort()))
    }

    private fun spinLoopRom(): ByteArray = testRom {
        prgKb = 16
        chrKb = 0
        prg[0x0000] = 0x4C.toByte()
        prg[0x0001] = 0x00.toByte()
        prg[0x0002] = 0xC0.toByte()
        prg[0x0010] = 0x40.toByte()
        prg[0x3FFA] = 0x10.toByte()
        prg[0x3FFB] = 0xC0.toByte()
        prg[0x3FFC] = 0x00.toByte()
        prg[0x3FFD] = 0xC0.toByte()
    }
}
