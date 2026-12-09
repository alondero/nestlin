package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.isBitSet

data class MovieInput(
    val controller1: Int,
    val controller2: Int = 0,
    val commands: Int = 0,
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