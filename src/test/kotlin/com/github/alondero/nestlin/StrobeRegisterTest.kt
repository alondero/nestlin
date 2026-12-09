package com.github.alondero.nestlin

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class StrobeRegisterTest {

    @Test
    fun `strobe high reloads the shift register from current buttons on write`() {
        val reg = StrobeRegister()

        reg.writeStrobe(1, currentButtons = Controller.Button.B.mask)

        assertThat(reg.read(currentButtons = Controller.Button.B.mask),
            equalTo(0x40.toByte()))
        reg.writeStrobe(0, currentButtons = Controller.Button.B.mask)

        assertThat(reg.read(0), equalTo(0x40.toByte()))
        assertThat(reg.read(0), equalTo(0x41.toByte()))
    }

    @Test
    fun `strobe low does not reload the shift register`() {
        val reg = StrobeRegister()
        reg.writeStrobe(1, currentButtons = 0)
        reg.writeStrobe(0, currentButtons = 0)

        reg.writeStrobe(0, currentButtons = 0xFF)
        repeat(8) {
            assertThat(reg.read(0), equalTo(0x40.toByte()))
        }
    }

    @Test
    fun `holding strobe high reloads the shift register on every write`() {
        val reg = StrobeRegister()

        reg.writeStrobe(1, currentButtons = Controller.Button.A.mask)
        reg.writeStrobe(1, currentButtons = Controller.Button.B.mask)
        reg.writeStrobe(1, currentButtons = Controller.Button.START.mask)

        reg.writeStrobe(0, currentButtons = 0)

        assertThat(reg.read(0), equalTo(0x40.toByte()))
        assertThat(reg.read(0), equalTo(0x40.toByte()))
        assertThat(reg.read(0), equalTo(0x40.toByte()))
        assertThat(reg.read(0), equalTo(0x41.toByte()))
    }

    @Test
    fun `read returns A bit while strobe is high even if other buttons are pressed`() {
        val reg = StrobeRegister()
        val allButtonsExceptA = (0xFF and Controller.Button.A.mask.inv())
        reg.writeStrobe(1, currentButtons = allButtonsExceptA)

        repeat(20) {
            assertThat(reg.read(currentButtons = allButtonsExceptA),
                equalTo(0x40.toByte()))
        }
    }

    @Test
    fun `read shifts the register right with 1s after the eight bits are consumed`() {
        val reg = StrobeRegister()
        reg.writeStrobe(1, currentButtons = Controller.Button.A.mask)
        reg.writeStrobe(0, currentButtons = 0)

        assertThat(reg.read(0), equalTo(0x41.toByte()))
        repeat(7) {
            assertThat(reg.read(0), equalTo(0x40.toByte()))
        }
        repeat(5) {
            assertThat(reg.read(0), equalTo(0x41.toByte()))
        }
    }

    @Test
    fun `open-bus mask 0x40 is OR'd into every read`() {
        val reg = StrobeRegister()
        // Latch all 1s into the shift register.
        reg.writeStrobe(1, currentButtons = 0xFF)
        reg.writeStrobe(0, currentButtons = 0)

        // Reads 1-8 must all be 0x41: data bit = 1 (every button pressed) AND'd
        repeat(8) {
            assertThat(reg.read(currentButtons = 0xFF), equalTo(0x41.toByte()))
        }
    }

    @Test
    fun `peek returns the next data bit without shifting`() {
        val reg = StrobeRegister()
        reg.writeStrobe(1, currentButtons = Controller.Button.A.mask)
        reg.writeStrobe(0, currentButtons = 0)

        repeat(3) {
            assertThat(reg.peek(currentButtons = 0), equalTo(0x41.toByte()))
        }
        assertThat(reg.read(0), equalTo(0x41.toByte()))
        assertThat(reg.peek(0), equalTo(0x40.toByte()))
        assertThat(reg.read(0), equalTo(0x40.toByte()))
    }

    @Test
    fun `peek while strobe is high reads currentButtons without shifting`() {
        val reg = StrobeRegister()
        reg.writeStrobe(1, currentButtons = 0)

        repeat(5) {
            assertThat(reg.peek(currentButtons = 0), equalTo(0x40.toByte()))
        }
        assertThat(reg.peek(currentButtons = Controller.Button.A.mask),
            equalTo(0x41.toByte()))
    }

    @Test
    fun `onButtonsChanged while strobe high mirrors into the shift register`() {
        val reg = StrobeRegister()
        reg.writeStrobe(1, currentButtons = 0)

        reg.onButtonsChanged(currentButtons = Controller.Button.A.mask)

        reg.writeStrobe(0, currentButtons = 0)

        assertThat(reg.read(0), equalTo(0x41.toByte()))
    }

    @Test
    fun `onButtonsChanged while strobe low is a no-op`() {
        val reg = StrobeRegister()
        reg.writeStrobe(1, currentButtons = Controller.Button.A.mask)
        reg.writeStrobe(0, currentButtons = 0)

        reg.onButtonsChanged(currentButtons = Controller.Button.A.mask or Controller.Button.B.mask)

        assertThat(reg.read(0), equalTo(0x41.toByte()))
        assertThat(reg.read(0), equalTo(0x40.toByte()))
        assertThat(reg.read(0), equalTo(0x40.toByte()))
        assertThat(reg.read(0), equalTo(0x40.toByte()))
    }

    @Test
    fun `saveState and loadState round-trip the shift register and strobe`() {
        val original = StrobeRegister()
        original.writeStrobe(1, currentButtons = 0xA5.toInt())
        original.writeStrobe(0, currentButtons = 0xA5.toInt())

        val out = ByteArrayOutputStream()
        original.saveState(DataOutputStream(out))
        val bytes = out.toByteArray()

        assertThat(bytes.size, equalTo(5))

        val restored = StrobeRegister()
        restored.loadState(DataInputStream(ByteArrayInputStream(bytes)))

        assertThat(restored.read(0), equalTo(0x41.toByte()))
        assertThat(restored.read(0), equalTo(0x40.toByte()))
        assertThat(restored.read(0), equalTo(0x41.toByte()))
    }

    @Test
    fun `strobe state survives the round trip independently`() {
        val reg = StrobeRegister()
        reg.writeStrobe(1, currentButtons = Controller.Button.A.mask)
        reg.writeStrobe(0, currentButtons = Controller.Button.A.mask)
        reg.writeStrobe(1, currentButtons = Controller.Button.A.mask)

        val out = ByteArrayOutputStream()
        reg.saveState(DataOutputStream(out))

        val restored = StrobeRegister()
        restored.loadState(DataInputStream(ByteArrayInputStream(out.toByteArray())))

        assertThat(restored.read(currentButtons = Controller.Button.A.mask),
            equalTo(0x41.toByte()))
    }
}
