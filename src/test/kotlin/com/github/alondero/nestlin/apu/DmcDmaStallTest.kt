package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.Apu
import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class DmcDmaStallTest {

    @Test
    fun `sample fetch stalls the CPU for four cycles`() {
        val (memory, apu) = Memory.createWithApu()
        val cpu = Cpu(memory)

        apu.handleRegisterWrite(0x10, 0x0F.toByte())
        apu.handleRegisterWrite(0x12, 0x00.toByte())
        apu.handleRegisterWrite(0x13, 0x00.toByte())
        apu.handleRegisterWrite(0x15, 0x10.toByte())

        apu.tick()

        assertThat(apu.dmc.sampleBuffer != null, equalTo(true))
        assertThat(cpu.workCyclesLeft, equalTo(4))

        repeat(4) { cpu.tick() }

        assertThat(cpu.workCyclesLeft, equalTo(0))
        assertThat(cpu.cycleCount, equalTo(4))
    }

    @Test
    fun `sample fetch stall delays an in-flight instruction without dropping it`() {
        val (memory, apu) = Memory.createWithApu()
        val cpu = Cpu(memory)
        memory[0x0000] = 0xEA.toSignedByte()

        cpu.tick()

        apu.handleRegisterWrite(0x10, 0x0F.toByte())
        apu.handleRegisterWrite(0x12, 0x00.toByte())
        apu.handleRegisterWrite(0x13, 0x00.toByte())
        apu.handleRegisterWrite(0x15, 0x10.toByte())
        apu.tick()

        assertThat(cpu.workCyclesLeft, equalTo(4))

        repeat(4) { cpu.tick() }
        assertThat(cpu.executionInFlight, equalTo(true))

        cpu.tick()

        assertThat(cpu.executionInFlight, equalTo(false))
        assertThat(cpu.registers.programCounter.toInt() and 0xFFFF, equalTo(1))
        assertThat(cpu.cycleCount, equalTo(6))
    }

    @Test
    fun `sample fetch waits for a read cycle instead of stalling before a write`() {
        val (memory, apu) = Memory.createWithApu()
        val cpu = Cpu(memory)
        memory[0x0000] = 0x20.toSignedByte()
        memory[0x0001] = 0x34.toSignedByte()
        memory[0x0002] = 0x12.toSignedByte()

        repeat(4) { cpu.tick() }
        val instructionWorkBeforeRetry = cpu.workCyclesLeft
        enableSample(apu)
        apu.tick()

        assertThat(apu.dmc.sampleBuffer == null, equalTo(true))
        assertThat(cpu.workCyclesLeft, equalTo(instructionWorkBeforeRetry))

        cpu.tick()
        apu.tick()

        assertThat(apu.dmc.sampleBuffer != null, equalTo(true))
        assertThat(cpu.workCyclesLeft, equalTo(4))
    }

    @Test
    fun `restored instruction state still rejects a stall before a write`() {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)
        memory[0x0000] = 0x20.toSignedByte()
        memory[0x0001] = 0x34.toSignedByte()
        memory[0x0002] = 0x12.toSignedByte()
        repeat(4) { cpu.tick() }

        val bytes = ByteArrayOutputStream().also { cpu.saveState(DataOutputStream(it)) }.toByteArray()
        val (restoredMemory, restoredApu) = Memory.createWithApu()
        val restored = Cpu(restoredMemory)
        restored.loadState(DataInputStream(ByteArrayInputStream(bytes)), SaveState.VERSION)
        enableSample(restoredApu)

        restoredApu.tick()

        assertThat(restoredApu.dmc.sampleBuffer == null, equalTo(true))
        assertThat(restored.workCyclesLeft, equalTo(2))
    }

    @Test
    fun `memory poke does not suppress a refill while the CPU is idle`() {
        val (memory, apu) = Memory.createWithApu()
        val cpu = Cpu(memory)
        cpu.idle = true
        enableSample(apu)

        memory.poke(0x0000, 0x42.toSignedByte())
        apu.tick()

        assertThat(apu.dmc.sampleBuffer != null, equalTo(true))
        assertThat(cpu.workCyclesLeft, equalTo(4))
    }


    @Test
    fun `sprite dma does not block a pending sample refill`() {
        val (memory, apu) = Memory.createWithApu()
        val cpu = Cpu(memory)
        memory[0x0000] = 0xEE.toSignedByte()
        memory[0x0001] = 0x14.toSignedByte()
        memory[0x0002] = 0x40.toSignedByte()
        repeat(5) { cpu.tick() }
        enableSample(apu)

        apu.tick()

        assertThat(apu.dmc.sampleBuffer != null, equalTo(true))
        assertThat(cpu.workCyclesLeft, equalTo(2))
    }

    @Test
    fun `sample fetch stall survives CPU save and load`() {
        val (memory, apu) = Memory.createWithApu()
        val cpu = Cpu(memory)

        apu.handleRegisterWrite(0x10, 0x0F.toByte())
        apu.handleRegisterWrite(0x12, 0x00.toByte())
        apu.handleRegisterWrite(0x13, 0x00.toByte())
        apu.handleRegisterWrite(0x15, 0x10.toByte())
        apu.tick()

        val bytes = ByteArrayOutputStream().also { cpu.saveState(DataOutputStream(it)) }.toByteArray()
        val (restoredMemory, _) = Memory.createWithApu()
        val restored = Cpu(restoredMemory)
        restored.loadState(DataInputStream(ByteArrayInputStream(bytes)), SaveState.VERSION)

        assertThat(restored.workCyclesLeft, equalTo(4))
        repeat(4) { restored.tick() }
        assertThat(restored.workCyclesLeft, equalTo(0))
    }

    private fun enableSample(apu: Apu) {
        apu.handleRegisterWrite(0x10, 0x0F.toByte())
        apu.handleRegisterWrite(0x12, 0x00.toByte())
        apu.handleRegisterWrite(0x13, 0x00.toByte())
        apu.handleRegisterWrite(0x15, 0x10.toByte())
    }
}
