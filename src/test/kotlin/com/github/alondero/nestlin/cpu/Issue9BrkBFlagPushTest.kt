package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.testutil.FakeInterruptController
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class Issue9BrkBFlagPushTest {

    private fun freshCpu() = Cpu(Memory.createWithApu().first).apply {
            reset()
            finishExecution()
        }


    @Test
    fun asByteIncludesBreakCommandAtBit4() {
        val status = ProcessorStatus().apply {
            carry = false
            zero = false
            interruptDisable = false
            decimalMode = false
            overflow = false
            negative = false
            breakCommand = false
        }

        val withoutB = status.asByte().toUnsignedInt() and 0x10
        assertThat(withoutB, equalTo(0))

        status.breakCommand = true
        val withB = status.asByte().toUnsignedInt() and 0x10
        assertThat(withB, equalTo(0x10))
        assertThat(status.asByte().toUnsignedInt() and 0x20, equalTo(0x20))
    }


    @Test
    fun brkPushesStatusWithBFlagSet() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x00.toSignedByte()
        cpu.memory[0x0001] = 0xAA.toSignedByte()
        cpu.memory[0xFFFE] = 0x00.toSignedByte()
        cpu.memory[0xFFFF] = 0x00.toSignedByte()
        cpu.registers.stackPointer = 0xFD.toSignedByte()
        cpu.processorStatus.apply {
            carry = false
            zero = false
            interruptDisable = false
            decimalMode = false
            overflow = false
            negative = false
        }

        cpu.executeNext()

        val pushedStatus = cpu.memory[0x01FB].toUnsignedInt()
        assertThat(pushedStatus and 0x10, equalTo(0x10))
        assertThat(pushedStatus and 0x20, equalTo(0x20))
        assertThat(cpu.processorStatus.interruptDisable, equalTo(true))
    }

    @Test
    fun brkResetsBreakCommandAfterPush() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x00.toSignedByte()
        cpu.memory[0x0001] = 0x00.toSignedByte()
        cpu.memory[0xFFFE] = 0x00.toSignedByte()
        cpu.memory[0xFFFF] = 0x00.toSignedByte()
        cpu.registers.stackPointer = 0xFD.toSignedByte()

        cpu.executeNext()

        assertThat(cpu.processorStatus.breakCommand, equalTo(false))
    }


    @Test
    fun irqPushesStatusWithBFlagClear() {
        val fakeController = FakeInterruptController()
        val cpu = Cpu(Memory.createWithApu().first, fakeController).apply {
            reset()
            finishExecution()
            registers.programCounter = 0x0000.toSignedShort()
            for (addr in 0x0000..0x000F) memory[addr] = 0xEA.toSignedByte()
            memory[0xFFFE] = 0x80.toSignedByte()
            memory[0xFFFF] = 0x00.toSignedByte()
            for (addr in 0x0080..0x008F) memory[addr] = 0xEA.toSignedByte()
            registers.stackPointer = 0xFD.toSignedByte()
            processorStatus.interruptDisable = false
        }

        fakeController.armIrq()
        cpu.executeNext()

        val pushedStatus = cpu.memory[0x01FB].toUnsignedInt()
        assertThat(pushedStatus and 0x10, equalTo(0))
        assertThat(pushedStatus and 0x20, equalTo(0x20))
    }
}
