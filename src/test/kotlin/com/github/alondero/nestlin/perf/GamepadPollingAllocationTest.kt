package com.github.alondero.nestlin.perf

import com.github.alondero.nestlin.Controller
import com.github.alondero.nestlin.input.FakeJInputComponent
import com.github.alondero.nestlin.input.FakeJInputController
import com.github.alondero.nestlin.input.GamepadConfig
import com.github.alondero.nestlin.input.MultiGamepadInput
import com.sun.management.ThreadMXBean
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory

@Tag("performance")
class GamepadPollingAllocationTest {
    @Test
    fun `warmed steady-state gamepad polls do not allocate`() {
        val bean = ManagementFactory.getThreadMXBean() as? ThreadMXBean
            ?: error("Gamepad allocation tests require com.sun.management.ThreadMXBean")
        check(bean.isThreadAllocatedMemorySupported) {
            "Gamepad allocation tests require JVM thread allocation measurement"
        }
        bean.isThreadAllocatedMemoryEnabled = true

        val hub = MultiGamepadInput(listOf(Controller(), Controller()), GamepadConfig())
        val initialized = MultiGamepadInput::class.java.getDeclaredField("initialized")
        initialized.isAccessible = true
        initialized.setBoolean(hub, true)
        val pov = FakeJInputComponent("POV", 0.375f)
        val stickX = FakeJInputComponent("x", 0.25f, analog = true)
        val button = FakeJInputComponent("Button 0", 0.0f)
        hub.assignGamepads(listOf(FakeJInputController("pad", arrayOf(pov, stickX, button))))
        repeat(10_000) { hub.poll() }

        val threadId = Thread.currentThread().threadId()
        var allocatedBytes = 0L
        repeat(1_000) {
            val before = bean.getThreadAllocatedBytes(threadId)
            hub.poll()
            allocatedBytes += bean.getThreadAllocatedBytes(threadId) - before
        }

        assertTrue(allocatedBytes < 1024,
            "steady-state gamepad polling allocated $allocatedBytes bytes across 1000 polls")
    }
}
