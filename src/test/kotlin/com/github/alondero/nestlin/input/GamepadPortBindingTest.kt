package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class GamepadPortBindingTest {

    private fun pressed(nes: Controller, button: Controller.Button): Boolean =
        nes.buttons and button.mask != 0

    @Test
    fun `mixed-case POV diagonal polls both chord buttons and releases them at center`() {
        val nes = Controller()
        val binding = GamepadInput(listOf(nes)).bindingFor(Player.ONE)
        val pov = FakeJInputComponent("POV", 0.125f)
        binding.attachController(FakeJInputController("pad", arrayOf(pov)))

        binding.poll()
        assertThat(pressed(nes, Controller.Button.UP), equalTo(true))
        assertThat(pressed(nes, Controller.Button.LEFT), equalTo(true))
        assertThat(pressed(nes, Controller.Button.DOWN), equalTo(false))
        assertThat(pressed(nes, Controller.Button.RIGHT), equalTo(false))

        pov.pollValue = 0.0f
        binding.poll()
        assertThat(nes.buttons and (Controller.Button.UP.mask or Controller.Button.DOWN.mask or
            Controller.Button.LEFT.mask or Controller.Button.RIGHT.mask), equalTo(0))
    }

    @Test
    fun `POV diagonal change moves the chord without dropping the shared cardinal`() {
        val nes = Controller()
        val binding = GamepadInput(listOf(nes)).bindingFor(Player.ONE)
        val pov = FakeJInputComponent("pov", 0.125f)
        binding.attachController(FakeJInputController("pad", arrayOf(pov)))

        binding.poll()
        pov.pollValue = 0.375f
        binding.poll()

        assertThat(pressed(nes, Controller.Button.UP), equalTo(true))
        assertThat(pressed(nes, Controller.Button.RIGHT), equalTo(true))
        assertThat(pressed(nes, Controller.Button.LEFT), equalTo(false))
        assertThat(pressed(nes, Controller.Button.DOWN), equalTo(false))
    }

    @Test
    fun `custom POV mapping overrides the default direction target`() {
        val nes = Controller()
        val config = GamepadConfig(bindings = mapOf("pov:pov:n" to "A"))
        val binding = GamepadInput(listOf(nes), config).bindingFor(Player.ONE)
        val pov = FakeJInputComponent("pov", 0.25f)
        binding.attachController(FakeJInputController("pad", arrayOf(pov)))

        binding.poll()

        assertThat(pressed(nes, Controller.Button.A), equalTo(true))
        assertThat(pressed(nes, Controller.Button.UP), equalTo(false))
    }

    @Test
    fun `colliding custom POV mappings keep the prior last-direction overwrite order`() {
        val nes = Controller()
        val config = GamepadConfig(bindings = mapOf(
            "pov:pov:n" to "UP",
            "pov:pov:s" to "UP",
        ))
        val binding = GamepadInput(listOf(nes), config).bindingFor(Player.ONE)
        val pov = FakeJInputComponent("pov", 0.25f)
        binding.attachController(FakeJInputController("pad", arrayOf(pov)))

        binding.poll()

        assertThat(pressed(nes, Controller.Button.UP), equalTo(false))
    }

    @Test
    fun `simultaneous opposing digital pad directions remain independently active`() {
        val nes = Controller()
        val binding = GamepadInput(listOf(nes)).bindingFor(Player.ONE)
        val left = FakeJInputComponent("left", 1.0f)
        val right = FakeJInputComponent("right", 1.0f)
        binding.attachController(FakeJInputController("pad", arrayOf(left, right)))

        binding.poll()

        assertThat(pressed(nes, Controller.Button.LEFT), equalTo(true))
        assertThat(pressed(nes, Controller.Button.RIGHT), equalTo(true))
    }
}
