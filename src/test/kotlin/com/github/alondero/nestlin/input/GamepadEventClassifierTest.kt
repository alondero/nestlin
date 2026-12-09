package com.github.alondero.nestlin.input

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class GamepadEventClassifierTest {

    @Test
    fun `axis returns null when value is inside the deadzone`() {
        assertThat(
            GamepadEventClassifier.axisTransition("x", 0.2f, deadzone = 0.5f, wasPos = false, wasNeg = false),
            equalTo(null),
        )
    }

    @Test
    fun `axis fires when positive direction goes inactive to active`() {
        val binding = GamepadEventClassifier.axisTransition(
            componentId = "x",
            value = 0.8f,
            deadzone = 0.5f,
            wasPos = false, wasNeg = false,
        )
        assertThat(binding, equalTo(GamepadBinding.Axis("x", AxisDirection.POSITIVE)))
    }

    @Test
    fun `axis fires when negative direction goes inactive to active`() {
        val binding = GamepadEventClassifier.axisTransition(
            componentId = "y",
            value = -0.8f,
            deadzone = 0.5f,
            wasPos = false, wasNeg = false,
        )
        assertThat(binding, equalTo(GamepadBinding.Axis("y", AxisDirection.NEGATIVE)))
    }

    @Test
    fun `axis does not fire if the same direction was already active`() {
        val binding = GamepadEventClassifier.axisTransition(
            componentId = "x",
            value = 0.8f,
            deadzone = 0.5f,
            wasPos = true, wasNeg = false,
        )
        assertThat(binding, equalTo(null))
    }

    @Test
    fun `pov returns CENTER when value is off`() {
        assertThat(GamepadEventClassifier.povDirection(0f), equalTo(PovDirection.CENTER))
    }

    @Test
    fun `pov maps each cardinal float to the matching compass direction`() {
        assertThat(GamepadEventClassifier.povDirection(0.25f), equalTo(PovDirection.N))
        assertThat(GamepadEventClassifier.povDirection(0.5f), equalTo(PovDirection.E))
        assertThat(GamepadEventClassifier.povDirection(0.75f), equalTo(PovDirection.S))
        assertThat(GamepadEventClassifier.povDirection(1.0f), equalTo(PovDirection.W))
    }

    @Test
    fun `pov maps each diagonal float to the matching intercardinal direction`() {
        assertThat(GamepadEventClassifier.povDirection(0.125f), equalTo(PovDirection.NW))
        assertThat(GamepadEventClassifier.povDirection(0.375f), equalTo(PovDirection.NE))
        assertThat(GamepadEventClassifier.povDirection(0.625f), equalTo(PovDirection.SE))
        assertThat(GamepadEventClassifier.povDirection(0.875f), equalTo(PovDirection.SW))
    }

    @Test
    fun `pov transition fires when a new direction becomes active`() {
        val binding = GamepadEventClassifier.povTransition(
            componentId = "pov",
            value = 0.25f,
            previousActive = emptySet(),
        )
        assertThat(binding, equalTo(GamepadBinding.Pov("pov", PovDirection.N)))
    }

    @Test
    fun `pov transition is null when the active set is unchanged`() {
        val binding = GamepadEventClassifier.povTransition(
            componentId = "pov",
            value = 0.25f,
            previousActive = setOf(PovDirection.N),
        )
        assertThat(binding, equalTo(null))
    }

    @Test
    fun `pov transition returns the new direction when it differs from the previous one`() {
        val binding = GamepadEventClassifier.povTransition(
            componentId = "pov",
            value = 0.25f,
            previousActive = setOf(PovDirection.NW),
        )
        assertThat(binding, equalTo(GamepadBinding.Pov("pov", PovDirection.N)))
    }
}
