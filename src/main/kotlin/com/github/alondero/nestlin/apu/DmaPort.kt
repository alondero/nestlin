package com.github.alondero.nestlin.apu

interface DmaPort {
    operator fun get(address: Int): Byte

    fun stallCpu(cycles: Int): Boolean
}
