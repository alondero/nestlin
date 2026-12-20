package com.github.alondero.nestlin.cpu

object InterruptPolicy {

    data class Decision(
        val kind: InterruptKind?,
        val armed: Boolean,
    )

    fun decide(
        nmiPending: Boolean,
        irqPending: Boolean,
        alreadyArmed: Boolean,
        interruptDisable: Boolean,
        idle: Boolean,
    ): Decision {
        if (nmiPending) {
            if (idle || alreadyArmed) return Decision(InterruptKind.NMI, armed = alreadyArmed)
            return Decision(kind = null, armed = true)
        }
        if (irqPending && !interruptDisable) return Decision(InterruptKind.IRQ, armed = false)
        return Decision(kind = null, armed = false)
    }
}
