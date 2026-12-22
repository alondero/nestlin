package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin

fun Nestlin.runOneFrame() {
    val alreadyCompleted = ppu.frameJustCompleted()
    if (alreadyCompleted) {
        stepCpuCycle()
        ppu.frameJustCompleted()
        return
    }
    do {
        advance(Int.MAX_VALUE)
    } while (!ppu.frameJustCompleted())
}
