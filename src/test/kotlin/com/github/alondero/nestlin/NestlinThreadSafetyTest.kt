package com.github.alondero.nestlin

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.lang.reflect.Modifier

class NestlinThreadSafetyTest {

    @Test
    fun `running field is @Volatile for cross-thread visibility`() {
        val runningField = com.github.alondero.nestlin.session.RunLoop::class.java
            .getDeclaredField("running")
        val isVolatile = (runningField.modifiers and Modifier.VOLATILE) != 0
        assertThat(
            "RunLoop.running must be @Volatile so that stop() called from a " +
                "different thread is observed by the emulation thread's " +
                "while (running) loop. Without it, the JVM memory model " +
                "permits the emulation thread to cache the read and the " +
                "loop may run forever (issue #12).",
            isVolatile,
            equalTo(true)
        )
    }

    @Test
    fun `stop called from another thread terminates start`() {
        val nes = Nestlin()
        val thread = Thread({ nes.start() }, "nestlin-test-emu")
        thread.isDaemon = true
        thread.start()

        val runningDeadline = System.nanoTime() + 2_000_000_000L
        while (!nes.runLoop.isRunning && System.nanoTime() < runningDeadline) {
            Thread.sleep(1)
        }
        org.junit.jupiter.api.Assertions.assertTrue(
            nes.runLoop.isRunning,
            "Nestlin.start() did not enter the emulation loop within 2s",
        )

        nes.stop()

        thread.join(2_000)
        if (thread.isAlive) {
            thread.interrupt()
            thread.join(1_000)
            throw org.opentest4j.AssertionFailedError(
                "Nestlin.start() did not return within 2s of stop(). " +
                    "The running flag is likely not @Volatile — see issue #12."
            )
        }
    }
}
