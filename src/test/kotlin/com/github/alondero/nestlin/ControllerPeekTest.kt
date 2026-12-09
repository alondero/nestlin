package com.github.alondero.nestlin

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class ControllerPeekTest {

    @Test
    fun `peek returns the next data bit without advancing the shift register`() {
        val controller = Controller()
        controller.setButton(Controller.Button.A, true)
        controller.write(1)
        controller.write(0)

        assertThat(controller.peek(), equalTo(0x41.toByte()))
        assertThat(controller.peek(), equalTo(0x41.toByte()))

        assertThat(controller.read(), equalTo(0x41.toByte()))
        assertThat(controller.read(), equalTo(0x40.toByte()))
    }

    @Test
    fun `peek does not disturb an in-progress read sequence`() {
        val controller = Controller()
        controller.setButton(Controller.Button.B, true)
        controller.write(1)
        controller.write(0)

        assertThat(controller.read(), equalTo(0x40.toByte()))
        assertThat(controller.peek(), equalTo(0x41.toByte()))
        assertThat(controller.read(), equalTo(0x41.toByte()))
    }
}
