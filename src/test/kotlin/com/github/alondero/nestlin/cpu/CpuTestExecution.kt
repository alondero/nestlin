package com.github.alondero.nestlin.cpu

internal fun Cpu.executeNext() {
    tick()
    while (executionInFlight) tick()
}

internal fun Cpu.finishExecution() {
    while (executionInFlight) tick()
}
