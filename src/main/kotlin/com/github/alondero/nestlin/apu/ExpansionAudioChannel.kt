package com.github.alondero.nestlin.apu

interface ExpansionAudioChannel {
    fun tick(cycles: Int)

    fun currentSample(): Float
}
