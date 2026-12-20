package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.isBitSet

data class MovieZapperInput(
    val x: Int = 0,
    val y: Int = 0,
    val button: Int = 0,
    val bogo: Int = 0,
    val zapHit: Long = 0,
)

data class MovieInput(
    val controller1: Int,
    val controller2: Int = 0,
    val commands: Int = 0,
    val controller3: Int = 0,
    val controller4: Int = 0,
    val zapper1: MovieZapperInput? = null,
    val zapper2: MovieZapperInput? = null,
) {
    private val hasHardReset: Boolean get() = commands.isBitSet(Movie.HARD_RESET_BIT)

    private val hasSoftReset: Boolean get() = commands.isBitSet(Movie.SOFT_RESET_BIT)

    fun applyCommands(
        nestlin: Nestlin,
        serviceReset: () -> Unit = {},
    ) {
        if (hasHardReset) {
            nestlin.powerReset()
            serviceReset()
        } else if (hasSoftReset) {
            nestlin.softReset()
            serviceReset()
        }
    }
}