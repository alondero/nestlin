package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.testutil.FakeInterruptController
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.github.alondero.nestlin.toUnsignedInt
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class Issue9BrkBFlagPushTest {

    private fun freshCpu() = Cpu(Memory.createWithApu().first).apply {
        reset()
        finishExecution()
    }

    @Test
    fun phpPushesStatusWithBFlagSet() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x08.toSignedByte()
        cpu.registers.stackPointer = 0xFD.toSignedByte()
        cpu.processorStatus.apply {
            carry = true
            zero = false
            interruptDisable = true
            decimalMode = false
            overflow = false
            negative = false
        }

        cpu.executeNext()

        val pushedStatus = cpu.memory[0x01FD].toUnsignedInt()
        assertThat(pushedStatus and 0x10, equalTo(0x10))
        assertThat(pushedStatus and 0x20, equalTo(0x20))
        assertThat(cpu.processorStatus.asByte().toUnsignedInt() and 0x10, equalTo(0))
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
        assertThat(cpu.processorStatus.asByte().toUnsignedInt() and 0x10, equalTo(0))
        assertThat(cpu.processorStatus.interruptDisable, equalTo(true))
    }

    @Test
    fun plpDoesNotMakeBit4APersistentStatusFlag() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x28.toSignedByte()
        cpu.registers.stackPointer = 0xFC.toSignedByte()
        cpu.memory[0x01FD] = 0xFF.toSignedByte()

        cpu.executeNext()

        val status = cpu.processorStatus.asByte().toUnsignedInt()
        assertThat(status and 0x10, equalTo(0))
        assertThat(status and 0x20, equalTo(0x20))
        assertThat(cpu.processorStatus.negative, equalTo(true))
        assertThat(cpu.processorStatus.overflow, equalTo(true))
        assertThat(cpu.processorStatus.carry, equalTo(true))
    }

    @Test
    fun rtiDoesNotMakeBit4APersistentStatusFlag() {
        val cpu = freshCpu()
        cpu.registers.programCounter = 0x0000.toSignedShort()
        cpu.memory[0x0000] = 0x40.toSignedByte()
        cpu.registers.stackPointer = 0xFB.toSignedByte()
        cpu.memory[0x01FC] = 0xFF.toSignedByte()
        cpu.memory[0x01FD] = 0x00.toSignedByte()
        cpu.memory[0x01FE] = 0x80.toSignedByte()

        cpu.executeNext()

        val status = cpu.processorStatus.asByte().toUnsignedInt()
        assertThat(status and 0x10, equalTo(0))
        assertThat(cpu.processorStatus.negative, equalTo(true))
        assertThat(cpu.processorStatus.overflow, equalTo(true))
        assertThat(cpu.processorStatus.carry, equalTo(true))
        assertThat(cpu.registers.programCounter, equalTo(0x8000.toSignedShort()))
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

    @Test
    fun `save load round trip preserves architectural status without persistent bit4`() {
        val source = Cpu(Memory.createWithApu().first)
        source.processorStatus.apply {
            carry = true
            zero = false
            interruptDisable = true
            decimalMode = true
            overflow = true
            negative = true
        }
        val bytes = ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use(source::saveState)
        }.toByteArray()

        val restored = Cpu(Memory.createWithApu().first)
        DataInputStream(ByteArrayInputStream(bytes)).use(restored::loadState)

        assertThat(restored.processorStatus.asByte(), equalTo(source.processorStatus.asByte()))
        assertThat(restored.processorStatus.asByte().toUnsignedInt() and 0x10, equalTo(0))
        assertThat(restored.processorStatus.carry, equalTo(true))
        assertThat(restored.processorStatus.decimalMode, equalTo(true))
        assertThat(restored.processorStatus.overflow, equalTo(true))
        assertThat(restored.processorStatus.negative, equalTo(true))
    }
}
