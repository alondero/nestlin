package com.github.alondero.nestlin.cpu

interface StallSource {
    fun stallFor(cycles: Int)

    fun startOamDma(page: Int)
}
