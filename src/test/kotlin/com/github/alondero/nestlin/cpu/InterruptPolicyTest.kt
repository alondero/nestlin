package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.testutil.FakeInterruptController
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class InterruptPolicyTest {

    @Test
    fun `NMI takes precedence over IRQ`() {
        val decision = InterruptPolicy.decide(
            nmiPending = true,
            irqPending = true,
            alreadyArmed = true,
            interruptDisable = false,
            idle = false,
        )

        assertThat(decision.kind, equalTo(InterruptKind.NMI))
    }

    @Test
    fun `NMI arms on the first call and dispatches on the second`() {
        val first = InterruptPolicy.decide(
            nmiPending = true,
            irqPending = false,
            alreadyArmed = false,
            interruptDisable = false,
            idle = false,
        )
        val second = InterruptPolicy.decide(
            nmiPending = true,
            irqPending = false,
            alreadyArmed = first.armed,
            interruptDisable = false,
            idle = false,
        )
        val repeatedQuery = InterruptPolicy.decide(
            nmiPending = true,
            irqPending = false,
            alreadyArmed = second.armed,
            interruptDisable = false,
            idle = false,
        )

        assertThat(first.kind, equalTo(null))
        assertThat(first.armed, equalTo(true))
        assertThat(second.kind, equalTo(InterruptKind.NMI))
        assertThat(second.armed, equalTo(true))
        assertThat(repeatedQuery.kind, equalTo(InterruptKind.NMI))
        assertThat(repeatedQuery.armed, equalTo(true))
    }

    @Test
    fun `clearing the NMI latch inside the latency window suppresses dispatch`() {
        val armed = InterruptPolicy.decide(
            nmiPending = true,
            irqPending = false,
            alreadyArmed = false,
            interruptDisable = false,
            idle = false,
        )
        val cleared = InterruptPolicy.decide(
            nmiPending = false,
            irqPending = false,
            alreadyArmed = armed.armed,
            interruptDisable = false,
            idle = false,
        )

        assertThat(armed.kind, equalTo(null))
        assertThat(armed.armed, equalTo(true))
        assertThat(cleared.kind, equalTo(null))
        assertThat(cleared.armed, equalTo(false))
    }

    @Test
    fun `idle park dispatches NMI immediately`() {
        val decision = InterruptPolicy.decide(
            nmiPending = true,
            irqPending = false,
            alreadyArmed = false,
            interruptDisable = false,
            idle = true,
        )

        assertThat(decision.kind, equalTo(InterruptKind.NMI))
        assertThat(decision.armed, equalTo(false))
    }

    @Test
    fun `interrupt disable gates IRQ but not NMI`() {
        val irq = InterruptPolicy.decide(
            nmiPending = false,
            irqPending = true,
            alreadyArmed = false,
            interruptDisable = true,
            idle = false,
        )
        val nmi = InterruptPolicy.decide(
            nmiPending = true,
            irqPending = false,
            alreadyArmed = true,
            interruptDisable = true,
            idle = false,
        )

        assertThat(irq.kind, equalTo(null))
        assertThat(nmi.kind, equalTo(InterruptKind.NMI))
    }

    @Test
    fun `production controller and fake controller produce the same interrupt sequence`() {
        val productionNmi = ControllableNmiSource()
        val productionIrq = ControllableIrqSource()
        val production = NesInterruptController(
            nmiSource = productionNmi,
            irqSources = listOf(productionIrq),
        )
        val fake = FakeInterruptController()

        data class Step(val nmi: Boolean, val irq: Boolean, val idle: Boolean, val interruptDisable: Boolean)

        val steps = listOf(
            Step(nmi = false, irq = false, idle = false, interruptDisable = false),
            Step(nmi = true, irq = true, idle = false, interruptDisable = false),
            Step(nmi = true, irq = true, idle = false, interruptDisable = false),
            Step(nmi = true, irq = true, idle = false, interruptDisable = false),
            Step(nmi = false, irq = false, idle = false, interruptDisable = false),
            Step(nmi = true, irq = true, idle = true, interruptDisable = true),
            Step(nmi = false, irq = true, idle = false, interruptDisable = true),
            Step(nmi = false, irq = true, idle = false, interruptDisable = false),
        )

        val productionSequence = steps.map { step ->
            productionNmi.pending = step.nmi
            productionIrq.pending = step.irq
            production.pendingInterrupt(step.idle, step.interruptDisable) to production.nmiArmed
        }
        val fakeSequence = steps.map { step ->
            if (step.nmi) fake.armNmi() else fake.clearNmi()
            if (step.irq) fake.armIrq() else fake.clearIrq()
            fake.pendingInterrupt(step.idle, step.interruptDisable) to fake.nmiArmed
        }

        assertThat(fakeSequence, equalTo(productionSequence))
    }

    private class ControllableNmiSource : NmiSource {
        var pending = false
        override fun nmiPending(): Boolean = pending
        override fun acknowledgeNmi() { pending = false }
    }

    private class ControllableIrqSource : IrqSource {
        var pending = false
        override fun irqPending(): Boolean = pending
    }
}
