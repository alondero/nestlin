package com.github.alondero.nestlin.input

internal object GamepadEventClassifier {

    fun axisDirection(value: Float, deadzone: Float): AxisDirection? =
        when {
            value > deadzone -> AxisDirection.POSITIVE
            value < -deadzone -> AxisDirection.NEGATIVE
            else -> null
        }

    fun axisTransition(
        componentId: String,
        value: Float,
        deadzone: Float,
        wasPos: Boolean,
        wasNeg: Boolean,
    ): GamepadBinding.Axis? {
        val now = axisDirection(value, deadzone) ?: return null
        val wasActive = if (now == AxisDirection.POSITIVE) wasPos else wasNeg
        return if (wasActive) null else GamepadBinding.Axis(componentId, now)
    }

    fun povDirection(value: Float): PovDirection = when (value) {
        0.125f -> PovDirection.NW
        0.25f -> PovDirection.N
        0.375f -> PovDirection.NE
        0.5f -> PovDirection.E
        0.625f -> PovDirection.SE
        0.75f -> PovDirection.S
        0.875f -> PovDirection.SW
        1.0f -> PovDirection.W
        else -> PovDirection.CENTER
    }

    fun povTransition(
        componentId: String,
        value: Float,
        previousActive: Set<PovDirection>,
    ): GamepadBinding.Pov? {
        val current = povDirection(value)
        return if (current in previousActive) null else GamepadBinding.Pov(componentId, current)
    }
}
