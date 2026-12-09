package com.github.alondero.nestlin

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class TwoControllerTest {

    @Test
    fun `port 1 and port 2 report independent buttons`() {
        val port1 = Controller()
        val port2 = Controller()

        port1.setButton(Controller.Button.A, true)
        port2.setButton(Controller.Button.B, true)

        port1.write(1); port1.write(0)
        port2.write(1); port2.write(0)

        assertThat(port1.read().toInt() and 0x01, equalTo(1))
        assertThat(port2.read().toInt() and 0x01, equalTo(0))

        assertThat(port1.read().toInt() and 0x01, equalTo(0))
        assertThat(port2.read().toInt() and 0x01, equalTo(1))
    }

    @Test
    fun `port 1 reads do not advance port 2 shift register`() {
        val port1 = Controller()
        val port2 = Controller()

        port2.setButton(Controller.Button.B, true)
        port2.write(1); port2.write(0)

        repeat(8) { port1.read() }

        assertThat(port2.read().toInt() and 0x01, equalTo(0))
        assertThat(port2.read().toInt() and 0x01, equalTo(1))
    }

    @Test
    fun `peek on each port returns the same bit without shifting`() {
        val port1 = Controller()
        val port2 = Controller()

        port1.setButton(Controller.Button.START, true)
        port2.setButton(Controller.Button.SELECT, true)
        port1.write(1); port1.write(0)
        port2.write(1); port2.write(0)

        assertThat(port1.peek(), equalTo(0x40.toByte()))
        assertThat(port1.peek(), equalTo(0x40.toByte()))
        assertThat(port2.peek(), equalTo(0x40.toByte()))
        assertThat(port2.peek(), equalTo(0x40.toByte()))

        port1.read(); port1.read(); port1.read()
        assertThat(port1.peek().toInt() and 0x01, equalTo(1))
        assertThat(port2.peek(), equalTo(0x40.toByte()))
    }

    @Test
    fun `Memory 0x4016 write strobes BOTH ports (hardware-accurate shared strobe)`() {
        val memory = Memory()
        memory.controller1.setButton(Controller.Button.A, true)
        memory.controller2.setButton(Controller.Button.B, true)

        memory[0x4016] = 1
        memory[0x4016] = 0

        memory[0x4016]
        assertThat(memory[0x4016].toInt() and 0x01, equalTo(0))
        memory[0x4017]
        assertThat(memory[0x4017].toInt() and 0x01, equalTo(1))
    }

    @Test
    fun `Memory 0x4016 read and 0x4017 read return independent bytes`() {
        val memory = Memory()
        memory.controller1.setButton(Controller.Button.A, true)
        memory.controller2.setButton(Controller.Button.B, true)

        memory[0x4016] = 1
        memory[0x4016] = 0

        assertThat(memory[0x4016].toInt() and 0x01, equalTo(1))
        assertThat(memory[0x4017].toInt() and 0x01, equalTo(0))

        assertThat(memory[0x4016].toInt() and 0x01, equalTo(0))
        assertThat(memory[0x4017].toInt() and 0x01, equalTo(1))
    }

    @Test
    fun `Memory peek of 0x4016 and 0x4017 does not advance either shift register`() {
        val memory = Memory()
        memory.controller1.setButton(Controller.Button.A, true)
        memory.controller2.setButton(Controller.Button.B, true)

        memory[0x4016] = 1
        memory[0x4016] = 0

        val p1Peek1 = memory.peek(0x4016)
        val p1Peek2 = memory.peek(0x4016)
        val p2Peek1 = memory.peek(0x4017)
        val p2Peek2 = memory.peek(0x4017)

        assertThat(p1Peek1, equalTo(p1Peek2))
        assertThat(p2Peek1, equalTo(p2Peek2))

        assertThat(memory[0x4016], equalTo(p1Peek1))
        assertThat(memory[0x4017], equalTo(p2Peek1))
    }
}
