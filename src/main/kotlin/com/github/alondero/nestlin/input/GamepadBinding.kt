package com.github.alondero.nestlin.input

sealed class GamepadBinding {
    abstract val storageKey: String

    abstract val displayName: String

    data class ButtonIndex(val index: Int) : GamepadBinding() {
        override val storageKey: String get() = "btn:$index"
        override val displayName: String get() = "pad $index"
    }

    data class Axis(val componentId: String, val direction: AxisDirection) : GamepadBinding() {
        override val storageKey: String get() = "axis:${componentId.lowercase()}:${direction.token}"
        override val displayName: String get() = "axis ${componentId.lowercase()}${direction.sign}"
    }

    data class Pov(val componentId: String, val direction: PovDirection) : GamepadBinding() {
        override val storageKey: String get() = "pov:${componentId.lowercase()}:${direction.token}"
        override val displayName: String get() = "${componentId.lowercase()} ${direction.label}"
    }

    companion object {
        fun fromStorageKey(key: String): GamepadBinding? {
            val parts = key.split(":")
            return when {
                parts.size == 2 && parts[0] == "btn" ->
                    parts[1].toIntOrNull()?.let(::ButtonIndex)
                parts.size == 3 && parts[0] == "axis" ->
                    AxisDirection.fromToken(parts[2])?.let { Axis(parts[1], it) }
                parts.size == 3 && parts[0] == "pov" ->
                    PovDirection.fromToken(parts[2])?.let { Pov(parts[1], it) }
                else -> null
            }
        }
    }
}

enum class AxisDirection(val token: String, val sign: String) {
    POSITIVE("pos", "+"),
    NEGATIVE("neg", "-");

    companion object {
        fun fromToken(token: String): AxisDirection? = when (token) {
            "pos" -> POSITIVE
            "neg" -> NEGATIVE
            else -> null
        }
    }
}

enum class PovDirection(val token: String, val label: String) {
    N("n", "N"), NE("ne", "NE"), E("e", "E"), SE("se", "SE"),
    S("s", "S"), SW("sw", "SW"), W("w", "W"), NW("nw", "NW"),
    CENTER("center", "center");

    companion object {
        fun fromToken(token: String): PovDirection? = when (token) {
            "n" -> N; "ne" -> NE; "e" -> E; "se" -> SE
            "s" -> S; "sw" -> SW; "w" -> W; "nw" -> NW
            "center" -> CENTER
            else -> null
        }
    }
}
