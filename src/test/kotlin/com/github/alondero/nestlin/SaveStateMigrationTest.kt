package com.github.alondero.nestlin

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.cpu.finishExecution
import com.github.alondero.nestlin.input.InputDevice
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path

class SaveStateMigrationTest {

    @Test
    fun `SaveState VERSION is 15 for four-controller input state`() {
        assertThat(SaveState.VERSION, equalTo(15))
    }

    @Test
    fun `v13 CPU status layout omits the legacy break side-channel byte`() {
        val v12Bytes = ByteArrayOutputStream().also { out ->
            Nestlin().apply {
                loadBytes(TestRoms.nestestBytes())
                powerReset()
                SaveState.save(this, out, version = 12)
            }
        }.toByteArray()
        val v13Bytes = ByteArrayOutputStream().also { out ->
            Nestlin().apply {
                loadBytes(TestRoms.nestestBytes())
                powerReset()
                SaveState.save(this, out, version = 13)
            }
        }.toByteArray()

        assertThat(v13Bytes.size, equalTo(v12Bytes.size - 1))
    }

    @Test
    fun `v12 save with legacy break side-channel loads into current code`() {
        val bytes = ByteArrayOutputStream().also { out ->
            Nestlin().apply {
                loadBytes(TestRoms.nestestBytes())
                powerReset()
                SaveState.save(this, out, version = 12)
            }
        }.toByteArray()

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            SaveState.load(this, ByteArrayInputStream(bytes))
        }
    }

    @Test
    fun `v11 save loads into current code without offset desync`() {
        val source = com.github.alondero.nestlin.apu.FrameCounter().apply {
            region = com.github.alondero.nestlin.Region.NTSC
            mode = com.github.alondero.nestlin.apu.FrameCounter.Mode.FIVE_STEP
            irqInhibit = true
            step = 2
            cyclesSinceReset = 17000
        }

        val v11Bytes = ByteArrayOutputStream().also { baos ->
            val dos = java.io.DataOutputStream(baos)
            dos.writeInt(source.mode.ordinal)
            dos.writeBoolean(source.irqInhibit)
            dos.writeInt(source.step)
            dos.writeInt(source.cyclesSinceReset)
        }.toByteArray()

        val restored = com.github.alondero.nestlin.apu.FrameCounter()
        restored.loadState(
            java.io.DataInputStream(ByteArrayInputStream(v11Bytes)),
            version = 11
        )
        assertThat(restored.mode, equalTo(source.mode))
        assertThat(restored.irqInhibit, equalTo(source.irqInhibit))
        assertThat(restored.step, equalTo(source.step))
        assertThat(restored.cyclesSinceReset, equalTo(source.cyclesSinceReset))
        assertNull(restored.pendingModeForTest(), "v11 save must load with no pending write")
        assertThat(restored.cyclesToResetForTest(), equalTo(0))
    }

    @Test
    fun `v12 save round-trips a queued pending $4017 write`() {
        val source = com.github.alondero.nestlin.apu.FrameCounter().apply {
            region = com.github.alondero.nestlin.Region.NTSC
            mode = com.github.alondero.nestlin.apu.FrameCounter.Mode.FOUR_STEP
            write4017(0x80.toByte(), cpuCycle = 0)
            repeat(1) { tick() }
        }
        assertThat(source.mode, equalTo(com.github.alondero.nestlin.apu.FrameCounter.Mode.FOUR_STEP))
        assertThat(source.pendingModeForTest(), equalTo(com.github.alondero.nestlin.apu.FrameCounter.Mode.FIVE_STEP))
        assertThat(source.cyclesToResetForTest(), equalTo(2))

        val bytes = ByteArrayOutputStream().also { baos ->
            source.saveState(java.io.DataOutputStream(baos))
        }.toByteArray()

        val restored = com.github.alondero.nestlin.apu.FrameCounter()
        restored.loadState(java.io.DataInputStream(ByteArrayInputStream(bytes)))
        assertThat(restored.mode, equalTo(com.github.alondero.nestlin.apu.FrameCounter.Mode.FOUR_STEP))
        assertThat(restored.pendingModeForTest(), equalTo(com.github.alondero.nestlin.apu.FrameCounter.Mode.FIVE_STEP))
        assertThat(restored.cyclesToResetForTest(), equalTo(2))

        val t1 = restored.tick()
        assertThat(t1.resetClock, equalTo(false))
        val resetTick = restored.tick()
        assertThat(restored.mode, equalTo(com.github.alondero.nestlin.apu.FrameCounter.Mode.FIVE_STEP))
        assertThat(resetTick.resetClock, equalTo(true))
    }

    @Test
    fun `v13 in-flight D3 state at indirect addressing divergence is rejected`() {
        val sourceMemory = Memory.createWithApu().first
        val source = Cpu(sourceMemory).apply {
            reset()
            finishExecution()
            registers.programCounter = 0x0000.toSignedShort()
            memory[0x0000] = 0xD3.toSignedByte()
            memory[0x0001] = 0x40.toSignedByte()
            memory[0x0040] = 0x00.toSignedByte()
            memory[0x0041] = 0x02.toSignedByte()
        }

        repeat(3) { source.tick() }

        val bytes = ByteArrayOutputStream().also { out ->
            source.saveState(DataOutputStream(out), version = 13)
        }.toByteArray()

        val target = Cpu(Memory.createWithApu().first)
        target.registers.accumulator = 0x77.toSignedByte()
        target.registers.programCounter = 0x1234.toSignedShort()
        target.workCyclesLeft = 9
        assertThrowsWithMessage<SaveState.IncompatibleSaveStateException>("legacy indirect addressing") {
            target.loadState(DataInputStream(ByteArrayInputStream(bytes)), version = 13)
        }
        assertThat(target.registers.accumulator, equalTo(0x77.toSignedByte()))
        assertThat(target.registers.programCounter, equalTo(0x1234.toSignedShort()))
        assertThat(target.workCyclesLeft, equalTo(9))
    }

    @Test
    fun `v5 round-trip preserves per-port device type across save and load`(@TempDir dir: Path) {
        val savePath = dir.resolve("state.nstl")

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            memory.setPortType(0, InputDevice.DeviceType.ZAPPER)
            memory.setPortType(1, InputDevice.DeviceType.NONE)
            SaveState.save(this, Files.newOutputStream(savePath))
        }

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            SaveState.load(this, Files.newInputStream(savePath))

            assertThat(memory.portType(0), equalTo(InputDevice.DeviceType.ZAPPER))
            assertThat(memory.portType(1), equalTo(InputDevice.DeviceType.NONE))
        }
    }

    @Test
    fun `v5 round-trip preserves StandardGamepad and resets to defaults on load`(@TempDir dir: Path) {
        val savePath = dir.resolve("state.nstl")

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            SaveState.save(this, Files.newOutputStream(savePath))
        }

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            assertThat(memory.portType(0), equalTo(InputDevice.DeviceType.STANDARD_GAMEPAD))
            assertThat(memory.portType(1), equalTo(InputDevice.DeviceType.STANDARD_GAMEPAD))

            SaveState.load(this, Files.newInputStream(savePath))

            assertThat(memory.portType(0), equalTo(InputDevice.DeviceType.STANDARD_GAMEPAD))
            assertThat(memory.portType(1), equalTo(InputDevice.DeviceType.STANDARD_GAMEPAD))
        }
    }


    @Test
    fun `v15 round-trip preserves fourscore controllers and adapter shift state`(@TempDir dir: Path) {
        val savePath = dir.resolve("state.nstl")

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            memory.useFourScore()
            memory.controller1.setButtonBitmap(Controller.Button.A.mask)
            memory.controller3.setButtonBitmap(Controller.Button.B.mask)
            memory[0x4016] = 1
            memory[0x4016] = 0
            memory[0x4016]
            SaveState.save(this, Files.newOutputStream(savePath))
        }

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            SaveState.load(this, Files.newInputStream(savePath))

            assertThat(memory.portType(0), equalTo(InputDevice.DeviceType.FOURSCORE))
            assertThat(memory.portType(1), equalTo(InputDevice.DeviceType.FOURSCORE))
            assertThat(memory.controller3.buttons, equalTo(Controller.Button.B.mask))
            assertThat("second $4016 bit continues the loaded shift position", memory[0x4016].toInt() and 1, equalTo(0))
            assertThat(memory[0x4016].toInt() and 1, equalTo(0))
            assertThat(memory[0x4016].toInt() and 1, equalTo(0))
            assertThat(memory[0x4016].toInt() and 1, equalTo(0))
            assertThat(memory[0x4016].toInt() and 1, equalTo(0))
            assertThat(memory[0x4016].toInt() and 1, equalTo(0))
            assertThat(memory[0x4016].toInt() and 1, equalTo(0))
            assertThat("controller 3 bit 0 follows after controller 1", memory[0x4016].toInt() and 1, equalTo(0))
            assertThat("controller 3 bit 1 is B", memory[0x4016].toInt() and 1, equalTo(1))
        }
    }

    @Test
    fun `v5 round-trip preserves controller button state alongside port type`(@TempDir dir: Path) {
        val savePath = dir.resolve("state.nstl")

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            memory.setPortType(0, InputDevice.DeviceType.ZAPPER)
            memory.controller2.setButton(Controller.Button.A, true)
            SaveState.save(this, Files.newOutputStream(savePath))
        }

        Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
            SaveState.load(this, Files.newInputStream(savePath))

            assertThat(memory[0x4016], equalTo(0.toByte()))

            memory[0x4016] = 1
            memory[0x4016] = 0
            assertThat(memory[0x4017].toInt() and 0x01, equalTo(1))
        }
    }
}
