package com.github.alondero.nestlin.input

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class ZapperPeekEditorSafetyTest {

    @Test
    fun `peek must not invoke the light sensor`() {
        val zapper = Zapper(
            triggerProvider = { false },
            lightSensor = { error("peek must not invoke the light sensor") },
        )

        assertThat(zapper.peek(), equalTo(0x48.toByte()))

        val port1 = Zapper(
            triggerProvider = { false },
            lightSensor = { error("peek must not invoke the light sensor (port 1)") },
            isPort2 = false,
        )
        assertThat(port1.peek(), equalTo(0.toByte()))
    }
}