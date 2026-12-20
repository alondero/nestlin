package com.github.alondero.nestlin.apu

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
    fun `sample fetch waits for a read cycle instead of stalling directly after a write`() {
        val (memory, apu) = Memory.createWithApu()
        val cpu = Cpu(memory)

        apu.handleRegisterWrite(0x10, 0x0F.toByte())
        apu.handleRegisterWrite(0x12, 0x00.toByte())
        apu.handleRegisterWrite(0x13, 0x00.toByte())
        apu.handleRegisterWrite(0x15, 0x10.toByte())
        memory[0x0000] = 0x42.toSignedByte()

        apu.tick()

        assertThat(apu.dmc.sampleBuffer == null, equalTo(true))
        assertThat(cpu.workCyclesLeft, equalTo(0))

        memory[0x0000]
        apu.tick()

        assertThat(apu.dmc.sampleBuffer != null, equalTo(true))
        assertThat(cpu.workCyclesLeft, equalTo(4))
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
}
