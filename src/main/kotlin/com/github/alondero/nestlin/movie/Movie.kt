package com.github.alondero.nestlin.movie

data class Movie(
    val romFilename: String,
    val romChecksum: String,
    val palFlag: Boolean = false,
    val rerecordCount: Int = 0,
    val guid: String = ZERO_GUID,
    val fourscore: Boolean = false,
    val port0: Int = PORT_GAMEPAD,
    val port1: Int = PORT_GAMEPAD,
    val port2: Int = PORT_NONE,
    val emuVersion: Int = NESTLIN_EMU_VERSION,
    val inputs: List<MovieInput> = emptyList(),
    val savestateBase64: String? = null,
) {
    val length: Int get() = inputs.size

    companion object {
        const val FM2_VERSION = 3
        const val NESTLIN_EMU_VERSION = 1
        const val ZERO_GUID = "00000000-0000-0000-0000-000000000000"
        const val PORT_GAMEPAD = 1
        const val PORT_ZAPPER = 2
        const val PORT_NONE = 0

        const val SOFT_RESET_BIT = 0
        const val HARD_RESET_BIT = 1
        const val SOFT_RESET = 1 shl SOFT_RESET_BIT
        const val HARD_RESET = 1 shl HARD_RESET_BIT
    }
}
