package com.github.alondero.nestlin.testutil

import com.github.alondero.nestlin.cpu.InterruptController
import com.github.alondero.nestlin.cpu.InterruptKind
import com.github.alondero.nestlin.cpu.InterruptPolicy

class FakeInterruptController : InterruptController {

    private var nmiPending = false
    private var irqPending = false

    var nmiArmed: Boolean = false
        private set

    var acknowledgedNmiCount: Int = 0
        private set
    var acknowledgedIrqCount: Int = 0
        private set

    fun armNmi() { nmiPending = true }

    fun clearNmi() {
        nmiPending = false
        nmiArmed = false
    }

    fun armIrq() { irqPending = true }

    fun clearIrq() { irqPending = false }

    fun reset() {
        nmiPending = false
        irqPending = false
        nmiArmed = false
        acknowledgedNmiCount = 0
        acknowledgedIrqCount = 0
    }

    override fun pendingInterrupt(idle: Boolean, interruptDisable: Boolean): InterruptKind? {
        val decision = InterruptPolicy.decide(
            nmiPending = nmiPending,
            irqPending = irqPending,
            alreadyArmed = nmiArmed,
            interruptDisable = interruptDisable,
            idle = idle,
        )
        nmiArmed = decision.armed
        return decision.kind
    }

    override fun acknowledge(kind: InterruptKind) {
        when (kind) {
            InterruptKind.NMI -> {
                nmiPending = false
                nmiArmed = false
                acknowledgedNmiCount++
            }
            InterruptKind.IRQ -> {
                irqPending = false
                acknowledgedIrqCount++
            }
        }
    }
}