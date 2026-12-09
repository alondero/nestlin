package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.Memory.CpuBusAccess
import com.github.alondero.nestlin.Memory.CpuBusOperation.READ
import com.github.alondero.nestlin.gamepak.GamePak
import com.github.alondero.nestlin.testutil.FakeInterruptController
import com.github.alondero.nestlin.testutil.spinLoopRom
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class CpuResetSequenceTest {

    @Test
    fun `power reset performs the seven-cycle bus sequence and lands on the reset vector`() {
        val fixture = fixture()
        fixture.cpu.reset()

        repeat(7) { fixture.cpu.tick() }

        assertThat(
            fixture.trace,
            equalTo(
                listOf(
                    access(0x0000, 0xFF),
                    access(0x0001, 0xFF),
                    access(0x0100, 0xFF),
                    access(0x01FF, 0xFF),
                    access(0x01FE, 0xFF),
                    access(0xFFFC, 0x00),
                    access(0xFFFD, 0xC0),
                )
            )
        )
        assertThat(fixture.cpu.registers.programCounter, equalTo(0xC000.toSignedShort()))
        assertThat(fixture.cpu.registers.stackPointer, equalTo(0xFD.toSignedByte()))
        assertThat(fixture.cpu.processorStatus.interruptDisable, equalTo(true))
        assertThat(fixture.cpu.executionInFlight, equalTo(false))
        assertThat(fixture.cpu.workCyclesLeft, equalTo(0))
    }

    @Test
    fun `reset sequence leaves cycleCount at zero so golden-log alignment is preserved`() {
        val fixture = fixture()
        fixture.cpu.reset()

        repeat(7) { fixture.cpu.tick() }

        assertThat(fixture.cpu.cycleCount, equalTo(0))
    }

    @Test
    fun `soft reset decrements the stack pointer through three stack reads`() {
        val fixture = fixture()
        fixture.cpu.reset()
        fixture.cpu.finishExecution()
        fixture.cpu.registers.stackPointer = 0x10.toSignedByte()
        fixture.cpu.registers.programCounter = 0xC000.toSignedShort()
        fixture.trace.clear()

        fixture.cpu.softReset()
        repeat(7) { fixture.cpu.tick() }

        assertThat(
            fixture.trace,
            equalTo(
                listOf(
                    access(0xC000, 0x4C),
                    access(0xC001, 0x00),
                    access(0x0110, 0xFF),
                    access(0x010F, 0xFF),
                    access(0x010E, 0xFF),
                    access(0xFFFC, 0x00),
                    access(0xFFFD, 0xC0),
                )
            )
        )
        assertThat(fixture.cpu.registers.stackPointer, equalTo(0x0D.toSignedByte()))
        assertThat(fixture.cpu.registers.programCounter, equalTo(0xC000.toSignedShort()))
    }

    @Test
    fun `soft reset preserves RAM and CPU registers except the interrupt disable flag`() {
        val fixture = fixture()
        fixture.cpu.reset()
        fixture.cpu.finishExecution()
        fixture.cpu.registers.accumulator = 0x42.toSignedByte()
        fixture.cpu.registers.indexX = 0x13.toSignedByte()
        fixture.cpu.registers.indexY = 0x77.toSignedByte()
        fixture.cpu.processorStatus.carry = true
        fixture.cpu.processorStatus.interruptDisable = false
        fixture.memory[0x0123] = 0x7E.toSignedByte()
        fixture.memory[0x0300] = 0x99.toSignedByte()

        fixture.cpu.softReset()
        fixture.cpu.finishExecution()

        assertThat(fixture.cpu.registers.accumulator, equalTo(0x42.toSignedByte()))
        assertThat(fixture.cpu.registers.indexX, equalTo(0x13.toSignedByte()))
        assertThat(fixture.cpu.registers.indexY, equalTo(0x77.toSignedByte()))
        assertThat(fixture.cpu.processorStatus.carry, equalTo(true))
        assertThat(fixture.cpu.processorStatus.interruptDisable, equalTo(true))
        assertThat(fixture.memory[0x0123], equalTo(0x7E.toSignedByte()))
        assertThat(fixture.memory[0x0300], equalTo(0x99.toSignedByte()))
    }

    @Test
    fun `power reset still wipes internal RAM to the post-power-up pattern`() {
        val fixture = fixture()
        fixture.cpu.reset()
        fixture.cpu.finishExecution()
        fixture.memory[0x0123] = 0x7E.toSignedByte()

        fixture.cpu.reset()
        fixture.cpu.finishExecution()

        assertThat(fixture.memory[0x0123], equalTo(0xFF.toSignedByte()))
    }

    @Test
    fun `a pending NMI cannot hijack the reset sequence`() {
        val fakeController = FakeInterruptController()
        val fixture = fixture(controller = fakeController)
        fakeController.armNmi()
        fixture.cpu.reset()

        repeat(7) { fixture.cpu.tick() }

        assertThat(fixture.cpu.nmiCount, equalTo(0))
        assertThat(fixture.cpu.registers.programCounter, equalTo(0xC000.toSignedShort()))

        fixture.cpu.executeNext()
        assertThat(fixture.cpu.nmiCount, equalTo(0))
        fixture.cpu.executeNext()
        assertThat(fixture.cpu.nmiCount, equalTo(1))
    }

    @Test
    fun `reset aborts an in-flight OAM DMA before running the sequence`() {
        val fixture = fixture()
        fixture.cpu.reset()
        fixture.cpu.finishExecution()
        fixture.memory[0x4014] = 0x03.toSignedByte()
        repeat(10) { fixture.cpu.tick() }
        fixture.trace.clear()

        fixture.cpu.softReset()
        repeat(7) { fixture.cpu.tick() }

        assertThat(
            fixture.trace,
            equalTo(
                listOf(
                    access(0xC000, 0x4C),
                    access(0xC001, 0x00),
                    access(0x01FD, 0xFF),
                    access(0x01FC, 0xFF),
                    access(0x01FB, 0xFF),
                    access(0xFFFC, 0x00),
                    access(0xFFFD, 0xC0),
                )
            )
        )
        assertThat(fixture.cpu.executionInFlight, equalTo(false))
    }

    @Test
    fun `reset wakes a parked idle CPU`() {
        val fixture = fixture()
        fixture.cpu.reset()
        fixture.cpu.finishExecution()
        fixture.cpu.idle = true

        fixture.cpu.softReset()
        fixture.cpu.finishExecution()

        assertThat(fixture.cpu.idle, equalTo(false))
        assertThat(fixture.cpu.registers.programCounter, equalTo(0xC000.toSignedShort()))
    }

    @Test
    fun `mid-sequence save restores the remaining reset bus cycles`() {
        val fixture = fixture()
        fixture.cpu.reset()
        fixture.cpu.tick()
        fixture.cpu.tick()
        val state = ByteArrayOutputStream().also { buffer ->
            DataOutputStream(buffer).use(fixture.cpu::saveState)
        }.toByteArray()

        val restored = fixture()
        restored.memory.clear()
        restored.memory.readCartridge(restored.cpu.currentGame!!)
        DataInputStream(ByteArrayInputStream(state)).use(restored.cpu::loadState)
        restored.trace.clear()
        restored.cpu.finishExecution()

        assertThat(
            restored.trace,
            equalTo(
                listOf(
                    access(0x0100, 0xFF),
                    access(0x01FF, 0xFF),
                    access(0x01FE, 0xFF),
                    access(0xFFFC, 0x00),
                    access(0xFFFD, 0xC0),
                )
            )
        )
        assertThat(restored.cpu.registers.programCounter, equalTo(0xC000.toSignedShort()))
        assertThat(restored.cpu.registers.stackPointer, equalTo(0xFD.toSignedByte()))
    }

    @Test
    fun `a save loaded with phase 7 (save taken on the completing tick) does not crash on the next tick`() {
        val fixture = fixture()
        fixture.cpu.reset()
        repeat(7) { fixture.cpu.tick() }
        assertThat(fixture.cpu.executionInFlight, equalTo(false))

        val fixture2 = fixture()
        fixture2.cpu.reset()
        repeat(6) { fixture2.cpu.tick() }
        fixture2.trace.clear()

        val bytes = serialisePhase7Completion(fixture2.cpu)
        val restored = fixture()
        restored.memory.clear()
        restored.memory.readCartridge(restored.cpu.currentGame!!)
        DataInputStream(ByteArrayInputStream(bytes)).use(restored.cpu::loadState)

        restored.cpu.tick()

        assertThat(restored.cpu.executionInFlight, equalTo(false))
        assertThat(restored.cpu.registers.programCounter, equalTo(0xC000.toSignedShort()))
    }

    private fun serialisePhase7Completion(cpu: com.github.alondero.nestlin.cpu.Cpu): ByteArray {
        val buf = ByteArrayOutputStream()
        DataOutputStream(buf).use { dos ->
            dos.writeByte(cpu.registers.stackPointer.toInt())
            dos.writeByte(cpu.registers.accumulator.toInt())
            dos.writeByte(cpu.registers.indexX.toInt())
            dos.writeByte(cpu.registers.indexY.toInt())
            dos.writeShort(cpu.registers.programCounter.toInt())
            dos.writeByte(cpu.processorStatus.asByte().toInt())
            dos.writeBoolean(cpu.processorStatus.breakCommand)
            dos.writeInt(cpu.workCyclesLeft)
            dos.writeBoolean(cpu.pageBoundaryFlag)
            dos.writeBoolean(cpu.idle)
            dos.writeInt(0)
            dos.writeInt(cpu.cycleCount)
            dos.writeBoolean(false)
            dos.writeBoolean(false)
            dos.writeInt(0)
            dos.writeBoolean(false)
            dos.writeBoolean(true)
            dos.writeShort(0xC000)
            dos.writeByte(0)
            dos.writeByte(7)
            dos.writeByte(0x00)
        }
        return buf.toByteArray()
    }


    private fun fixture(controller: InterruptController = FakeInterruptController()): Fixture {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory, controller)
        cpu.currentGame = GamePak(spinLoopRom(), "reset-sequence-test")
        val trace = mutableListOf<CpuBusAccess>()
        memory.cpuBusObserver = { trace.add(it) }
        return Fixture(cpu, memory, trace)
    }

    private fun access(address: Int, value: Int) =
        CpuBusAccess(READ, address, value.toSignedByte())

    private class Fixture(
        val cpu: Cpu,
        val memory: Memory,
        val trace: MutableList<CpuBusAccess>,
    )
}
