package com.github.alondero.nestlin.cpu

interface StallSource {
    fun stallFor(cycles: Int): Boolean

    fun startOamDma(page: Int)
}
