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

class InterruptCounterTest {

    @Test
    fun nmiCountIncrementsOncePerDispatchedNmi() {
        val fakeController = FakeInterruptController()
        val cpu = Cpu(Memory.createWithApu().first, fakeController).apply {
            currentGame = GamePak(spinLoopRom())
            reset()
            finishExecution()
        }
        assertThat(cpu.nmiCount, equalTo(0))
        assertThat(cpu.irqCount, equalTo(0))

        repeat(6) { cpu.tick() }

        fakeController.armNmi()

        cpu.executeNext()

        assertThat(cpu.nmiCount, equalTo(1))
        assertThat(cpu.irqCount, equalTo(0))
        assertThat(cpu.registers.programCounter, equalTo(0xC010.toSignedShort()))
        assertThat(fakeController.acknowledgedNmiCount, equalTo(1))

        repeat(20) { cpu.tick() }
        assertThat(cpu.nmiCount, equalTo(1))
    }

    @Test
    fun armedButSuppressedNmiDoesNotCount() {
        val fakeController = FakeInterruptController()
        val cpu = Cpu(Memory.createWithApu().first, fakeController).apply {
            reset()
            finishExecution()
            registers.programCounter = 0x0000.toSignedShort()
            for (addr in 0x0000..0x000F) memory[addr] = 0xEA.toSignedByte()
        }

        fakeController.armNmi()
        cpu.tick()
        assertThat(fakeController.nmiArmed, equalTo(true))
        assertThat(cpu.nmiCount, equalTo(0))

        fakeController.clearNmi()
        repeat(10) { cpu.tick() }
        assertThat(cpu.nmiCount, equalTo(0))
        assertThat("controller must have disarmed on clearNmi", fakeController.nmiArmed, equalTo(false))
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
        resetVector(0xC000)
    }
}
