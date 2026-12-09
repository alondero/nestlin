package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin

fun Nestlin.runOneFrame() {
    while (true) {
        stepCpuCycle()
        if (ppu.frameJustCompleted()) return
    }
}
