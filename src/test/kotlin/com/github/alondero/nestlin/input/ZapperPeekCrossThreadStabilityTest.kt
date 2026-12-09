package com.github.alondero.nestlin.input

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class ZapperPeekCrossThreadStabilityTest {

    @Test
    fun `peek returns only the two legal trigger states when the backing trigger is mutated off-thread`() {
        val trigger = AtomicBoolean(false)

        val zapper = Zapper(
            triggerProvider = { trigger.get() },
            lightSensor = { error("peek must not invoke the light sensor") },
        )

        val start = CountDownLatch(1)
        val stop = CountDownLatch(1)

        val writer = Thread({
            try {
                start.await()
                var i = 0
                while (i < 200_000 && stop.count > 0) {
                    trigger.set(!trigger.get())
                    i++
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }, "zapper-peek-stability-writer").apply { isDaemon = true; start() }

        val failure = AtomicReference<Throwable?>(null)
        val reader = Thread({
            try {
                start.await()
                var reads = 0
                while (reads < 200_000 && stop.count > 0) {
                    val b = zapper.peek().toInt() and 0xFF
                    if (b != 0x48 && b != 0x58) {
                        failure.compareAndSet(
                            null,
                            AssertionError("tear: peek returned 0x${Integer.toHexString(b)} after $reads reads"),
                        )
                        break
                    }
                    reads++
                }
            } catch (t: Throwable) {
                failure.compareAndSet(null, t)
            }
        }, "zapper-peek-stability-reader").apply { isDaemon = true; start() }

        start.countDown()
        writer.join(5_000)
        reader.join(5_000)
        stop.countDown()

        if (writer.isAlive || reader.isAlive) {
            throw AssertionError("reader/writer thread did not terminate; peek may have introduced blocking I/O")
        }

        failure.get()?.let { throw it }

        assertThat(zapper.peek(), equalTo(zapper.peek()))
    }
}