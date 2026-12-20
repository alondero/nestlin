package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Memory
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class ZapperTest {

    private fun zapper(trigger: Boolean, bright: Boolean, isPort2: Boolean = true) =
        Zapper(triggerProvider = { trigger }, lightSensor = { bright }, isPort2 = isPort2)

    @Test
    fun `trigger off, dark - open-bus plus light-off bit (0x48)`() {
        assertThat(zapper(trigger = false, bright = false).read(), equalTo(0x48.toByte()))
    }

    @Test
    fun `trigger off, bright - open-bus only, light bit cleared (0x40)`() {
        assertThat(zapper(trigger = false, bright = true).read(), equalTo(0x40.toByte()))
    }

    @Test
    fun `trigger on, dark - open-bus plus trigger plus light-off (0x58)`() {
        assertThat(zapper(trigger = true, bright = false).read(), equalTo(0x58.toByte()))
    }

    @Test
    fun `trigger on, bright - open-bus plus trigger, light bit cleared (0x50)`() {
        assertThat(zapper(trigger = true, bright = true).read(), equalTo(0x50.toByte()))
    }

    @Test
    fun `peek uses the inspection light snapshot rather than the live light sensor`() {
        var liveBright = true
        var snapshotBright = false
        val z = Zapper(
            triggerProvider = { false },
            lightSensor = { liveBright },
            lightSnapshot = { snapshotBright },
        )

        assertThat(z.read(), equalTo(0x40.toByte()))
        assertThat(z.peek(), equalTo(0x48.toByte()))

        snapshotBright = true
        assertThat(z.peek(), equalTo(0x40.toByte()))

        liveBright = false
        assertThat(z.read(), equalTo(0x48.toByte()))
        assertThat(z.peek(), equalTo(0x40.toByte()))
    }

    @Test
    fun `peek defaults to the dark-light bit when no inspection snapshot is installed`() {
        val z = zapper(trigger = true, bright = true)
        assertThat(z.read(), equalTo(0x50.toByte()))
        assertThat(z.peek(), equalTo(0x58.toByte()))
    }

    @Test
    fun `peek tracks the live trigger bit across provider changes`() {
        var trigger = false
        val z = Zapper(triggerProvider = { trigger }, lightSensor = { true  })
        assertThat(z.peek(), equalTo(0x48.toByte()))
        trigger = true
        assertThat(z.peek(), equalTo(0x58.toByte()))
    }

    @Test
    fun `a port-1 Zapper reads 0 regardless of trigger and light`() {
        assertThat(zapper(trigger = true, bright = true, isPort2 = false).read(), equalTo(0.toByte()))
        assertThat(zapper(trigger = false, bright = false, isPort2 = false).read(), equalTo(0.toByte()))
        assertThat(zapper(trigger = true, bright = true, isPort2 = false).peek(), equalTo(0.toByte()))
    }

    @Test
    fun `writeStrobe does not affect the next read - no shift register`() {
        val z = zapper(trigger = true, bright = true)
        z.writeStrobe(true)
        z.writeStrobe(false)
        assertThat(z.read(), equalTo(0x50.toByte()))
    }

    @Test
    fun `read reflects live provider changes between polls`() {
        var trigger = false
        var bright = false
        val z = Zapper(triggerProvider = { trigger }, lightSensor = { bright })

        assertThat(z.read(), equalTo(0x48.toByte()))
        trigger = true
        assertThat(z.read(), equalTo(0x58.toByte()))
        bright = true
        assertThat(z.read(), equalTo(0x50.toByte()))
    }

    @Test
    fun `Memory forwards providers to a Zapper plugged into port 2`() {
        var trigger = false
        var bright = false
        val memory = Memory()
        memory.setZapperProviders(trigger = { trigger }, light = { bright })
        memory.setPortType(1, InputDevice.DeviceType.ZAPPER)

        assertThat(memory[0x4017], equalTo(0x48.toByte()))
        trigger = true
        bright = true
        assertThat(memory[0x4017], equalTo(0x50.toByte()))
    }

    @Test
    fun `Memory picks up providers installed after the Zapper is plugged in`() {
        var bright = false
        val memory = Memory()
        memory.setPortType(1, InputDevice.DeviceType.ZAPPER)
        memory.setZapperProviders(trigger = { false }, light = { bright })

        assertThat(memory[0x4017], equalTo(0x48.toByte()))
        bright = true
        assertThat(memory[0x4017], equalTo(0x40.toByte()))
    }

    @Test
    fun `Memory zapper peek uses the installed inspection light snapshot`() {
        var liveBright = true
        var snapshotBright = false
        val memory = Memory()
        memory.setPortType(1, InputDevice.DeviceType.ZAPPER)
        memory.setZapperProviders(
            trigger = { false },
            light = { liveBright },
            lightSnapshot = { snapshotBright },
        )

        assertThat(memory[0x4017], equalTo(0x40.toByte()))
        assertThat(memory.peek(0x4017), equalTo(0x48.toByte()))

        snapshotBright = true
        assertThat(memory.peek(0x4017), equalTo(0x40.toByte()))

        liveBright = false
        assertThat(memory[0x4017], equalTo(0x48.toByte()))
        assertThat(memory.peek(0x4017), equalTo(0x40.toByte()))
    }
}
