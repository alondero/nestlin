package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller
import com.github.alondero.nestlin.Memory
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class InputDeviceTest {

    @Test
    fun `StandardGamepad delegates read peek and writeStrobe to the wrapped Controller`() {
        fun fixture(): Pair<Byte, Byte> {
            val controllerA = Controller()
            val controllerB = Controller()
            controllerA.setButton(Controller.Button.A, true)
            controllerB.setButton(Controller.Button.A, true)
            val deviceA: InputDevice = StandardGamepad(controllerA)
            controllerB.write(1); controllerB.write(0)
            deviceA.writeStrobe(true); deviceA.writeStrobe(false)
            return deviceA.read() to controllerB.read()
        }

        val (viaDevice, direct) = fixture()
        assertThat(viaDevice, equalTo(direct))
    }

    @Test
    fun `Zapper idle read reports open-bus plus dark-light bit`() {
        val zapper: InputDevice = Zapper()

        assertThat(zapper.read(), equalTo(0x48.toByte()))
        assertThat(zapper.peek(), equalTo(0x48.toByte()))
    }

    @Test
    fun `Zapper writeStrobe is a no-op`() {
        val zapper: InputDevice = Zapper()
        zapper.writeStrobe(true)
        zapper.writeStrobe(false)

        assertThat(zapper.read(), equalTo(0x48.toByte()))
    }

    @Test
    fun `NoDevice returns open-bus-only byte on read and peek`() {
        val empty: InputDevice = NoDevice()

        assertThat(empty.read(), equalTo(0x40.toByte()))
        assertThat(empty.peek(), equalTo(0x40.toByte()))
    }

    @Test
    fun `NoDevice writeStrobe is a no-op`() {
        val empty: InputDevice = NoDevice()
        empty.writeStrobe(true)
        empty.writeStrobe(false)

        assertThat(empty.read(), equalTo(0x40.toByte()))
    }

    @Test
    fun `Memory ports default to StandardGamepad`() {
        val memory = Memory()
        assertThat(memory.portType(0), equalTo(InputDevice.DeviceType.STANDARD_GAMEPAD))
        assertThat(memory.portType(1), equalTo(InputDevice.DeviceType.STANDARD_GAMEPAD))
        assertThat(memory.port1 is StandardGamepad, equalTo(true))
        assertThat(memory.port2 is StandardGamepad, equalTo(true))
    }

    @Test
    fun `setPortType swaps the device and portType reads back the new type`() {
        val memory = Memory()

        memory.setPortType(0, InputDevice.DeviceType.NONE)
        assertThat(memory.portType(0), equalTo(InputDevice.DeviceType.NONE))
        assertThat(memory.port1 is NoDevice, equalTo(true))

        memory.setPortType(0, InputDevice.DeviceType.ZAPPER)
        assertThat(memory.portType(0), equalTo(InputDevice.DeviceType.ZAPPER))
        assertThat(memory.port1 is Zapper, equalTo(true))

        memory.setPortType(0, InputDevice.DeviceType.STANDARD_GAMEPAD)
        assertThat(memory.portType(0), equalTo(InputDevice.DeviceType.STANDARD_GAMEPAD))
        assertThat(memory.port1 is StandardGamepad, equalTo(true))
    }

    @Test
    fun `setPortType preserves the underlying controller when swapping away from and back to StandardGamepad`() {
        val memory = Memory()
        val original = memory.controller1

        memory.setPortType(0, InputDevice.DeviceType.NONE)
        memory.setPortType(0, InputDevice.DeviceType.STANDARD_GAMEPAD)

        assertThat(memory.controller1 === original, equalTo(true))
    }


    @Test
    fun `FourScore multiplexes four controllers and port signatures across 24 reads`() {
        val memory = Memory()
        memory.setPortType(0, InputDevice.DeviceType.FOURSCORE)
        memory.controller1.setButtonBitmap(Controller.Button.A.mask)
        memory.controller2.setButtonBitmap(Controller.Button.SELECT.mask)
        memory.controller3.setButtonBitmap(Controller.Button.B.mask)
        memory.controller4.setButtonBitmap(Controller.Button.RIGHT.mask)

        memory[0x4016] = 1
        memory[0x4016] = 0

        assertThat(memory.peek(0x4016).toInt() and 1, equalTo(1))
        assertThat(memory.peek(0x4016).toInt() and 1, equalTo(1))

        fun bits(address: Int): List<Int> = (0 until 25).map { memory[address].toInt() and 1 }
        val port1Bits = bits(0x4016)
        val port2Bits = bits(0x4017)

        assertThat(port1Bits.subList(0, 8), equalTo(listOf(1, 0, 0, 0, 0, 0, 0, 0)))
        assertThat(port1Bits.subList(8, 16), equalTo(listOf(0, 1, 0, 0, 0, 0, 0, 0)))
        assertThat(port1Bits.subList(16, 24), equalTo(listOf(0, 0, 0, 1, 0, 0, 0, 0)))
        assertThat(port2Bits.subList(0, 8), equalTo(listOf(0, 0, 1, 0, 0, 0, 0, 0)))
        assertThat(port2Bits.subList(8, 16), equalTo(listOf(0, 0, 0, 0, 0, 0, 0, 1)))
        assertThat(port2Bits.subList(16, 24), equalTo(listOf(0, 0, 1, 0, 0, 0, 0, 0)))
        assertThat(port1Bits[24], equalTo(1))
        assertThat(port2Bits[24], equalTo(1))
    }

    @Test
    fun `Memory 0x4016 read returns open-bus-only after a port is set to NoDevice`() {
        val memory = Memory()
        memory.setPortType(0, InputDevice.DeviceType.NONE)

        repeat(8) {
            assertThat(memory[0x4016], equalTo(0x40.toByte()))
        }
    }

    @Test
    fun `Memory 0x4017 read reports Zapper idle byte after port 2 is set to Zapper`() {
        val memory = Memory()
        memory.setPortType(1, InputDevice.DeviceType.ZAPPER)

        repeat(8) {
            assertThat(memory[0x4017], equalTo(0x48.toByte()))
        }
    }

    @Test
    fun `Memory 0x4016 write still strobes the other port when one port is a stub device`() {
        val memory = Memory()
        memory.setPortType(0, InputDevice.DeviceType.NONE)
        memory.controller2.setButton(Controller.Button.A, true)

        memory[0x4016] = 1
        memory[0x4016] = 0

        assertThat(memory[0x4017].toInt() and 0x01, equalTo(1))
    }
}
