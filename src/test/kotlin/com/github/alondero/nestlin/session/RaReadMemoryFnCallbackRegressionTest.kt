package com.github.alondero.nestlin.session

import com.sun.jna.Memory
import com.sun.jna.Pointer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RaReadMemoryFnCallbackRegressionTest {


    @Test
    fun `RaReadMemoryFn extends JNA Callback so lambdas marshal as native function pointers`() {
        assertTrue(
            com.sun.jna.Callback::class.java.isAssignableFrom(RaReadMemoryFn::class.java),
            "RaReadMemoryFn must extend com.sun.jna.Callback so JNA can marshal " +
                "its lambdas as native callbacks in installMemoryReader."
        )
    }

    @Test
    fun `NativeRetroAchievementsService retains the active JNA callback wrapper as a strong reference`() {
        val cls = Class.forName("com.github.alondero.nestlin.session.NativeRetroAchievementsService")
        val field = try {
            cls.getDeclaredField("activeReaderWrapper")
        } catch (e: NoSuchFieldException) {
            null
        }
        assertNotNull(field,
            "NativeRetroAchievementsService must declare 'activeReaderWrapper' to " +
                "retain the JNA callback wrapper strongly. Without it, GC can reclaim " +
                "the wrapper mid-emulation while the C side still owns the function " +
                "pointer — every subsequent native call then lands in freed memory.")
        assertEquals(
            "com.github.alondero.nestlin.session.RaReadMemoryFn",
            field!!.type.name,
            "activeReaderWrapper must be of type RaReadMemoryFn"
        )
    }


    @Test
    fun `RaReadMemoryFn read declares 4 parameters matching the C ABI`() {
        val method = RaReadMemoryFn::class.java.declaredMethods
            .singleOrNull { it.name == "read" && it.parameterCount == 4 }
        assertNotNull(method,
            "RaReadMemoryFn must declare a 4-arg read method matching the C " +
                "ra_facade_read_memory_fn typedef (address, buffer, num_bytes, userdata). " +
                "Declared methods: ${RaReadMemoryFn::class.java.declaredMethods.map { "${it.name}(${it.parameterCount})" }}")
        assertEquals(Int::class.javaPrimitiveType, method!!.parameterTypes[0],
            "param 0 must be Int (uint32_t address)")
        assertSame(Pointer::class.java, method.parameterTypes[1],
            "param 1 must be Pointer (uint8_t* buffer)")
        assertEquals(Int::class.javaPrimitiveType, method.parameterTypes[2],
            "param 2 must be Int (uint32_t num_bytes)")
        assertSame(Pointer::class.java, method.parameterTypes[3],
            "param 3 must be Pointer (void* userdata) — nullable on Kotlin side")
    }


    @Test
    fun `wrapJvmReader copies JVM reader output into the native Pointer for small reads`() {
        val mem = Memory(16L)
        mem.clear()
        val jvm = JvmReadMemoryFn { address, buffer, numBytes ->
            for (i in 0 until numBytes) {
                buffer[i] = ((address + i) and 0xFF).toByte()
            }
            numBytes
        }
        val reader = wrapJvmReader(jvm, ByteArray(64))
        reader.read(0x0042, mem, 4, null)

        assertEquals(0x42.toByte(), mem.getByte(0L))
        assertEquals(0x43.toByte(), mem.getByte(1L))
        assertEquals(0x44.toByte(), mem.getByte(2L))
        assertEquals(0x45.toByte(), mem.getByte(3L))
    }

    @Test
    fun `wrapJvmReader returns 0 for zero-byte reads and skips the JVM reader entirely`() {
        val mem = Memory(1L)
        val jvmInvocations = java.util.concurrent.atomic.AtomicInteger(0)
        val jvm = JvmReadMemoryFn { _, _, _ ->
            jvmInvocations.incrementAndGet()
            99
        }
        val reader = wrapJvmReader(jvm, ByteArray(64))
        val written = reader.read(0x1000, mem, 0, null)
        assertEquals(0, written)
        assertEquals(0, jvmInvocations.get(),
            "wrapJvmReader must short-circuit zero-byte reads without calling the JVM reader")
    }

    @Test
    fun `wrapJvmReader clamps the write count to what the JVM reader actually wrote`() {
        val mem = Memory(16L)
        mem.clear()
        val jvm = JvmReadMemoryFn { _, buffer, _ ->
            buffer[0] = 0xAA.toByte()
            buffer[1] = 0xBB.toByte()
            2
        }
        val reader = wrapJvmReader(jvm, ByteArray(64))
        val written = reader.read(0, mem, 16, null)
        assertEquals(2, written)
        assertEquals(0xAA.toByte(), mem.getByte(0L))
        assertEquals(0xBB.toByte(), mem.getByte(1L))
        for (i in 2 until 16) {
            assertEquals(0.toByte(), mem.getByte(i.toLong()),
                "byte $i should be 0 (cleared), not stale scratch data")
        }
    }

    @Test
    fun `wrapJvmReader falls back to one-shot allocation when numBytes exceeds scratch`() {
        val mem = Memory(128L)
        mem.clear()
        val jvm = JvmReadMemoryFn { _, buffer, numBytes ->
            for (i in 0 until numBytes) buffer[i] = (i and 0xFF).toByte()
            numBytes
        }
        val reader = wrapJvmReader(jvm, ByteArray(64))
        reader.read(0, mem, 100, null)
        for (i in 0 until 100) {
            assertEquals((i and 0xFF).toByte(), mem.getByte(i.toLong()),
                "byte $i should match the JVM reader's output")
        }
    }

    @Test
    fun `wrapJvmReader defensively clamps written to numBytes`() {
        val mem = Memory(8L)
        mem.clear()
        val jvm = JvmReadMemoryFn { _, _, _ ->
            999
        }
        val reader = wrapJvmReader(jvm, ByteArray(64))
        val written = reader.read(0, mem, 8, null)
        assertTrue(written in 0..8,
            "wrapJvmReader must clamp written to [0, numBytes]; got $written for an 8-byte read")
    }

    @Test
    fun `wrapJvmReader accepts null userdata without NPE`() {
        val mem = Memory(4L)
        mem.clear()
        val reader = wrapJvmReader(JvmReadMemoryFn { _, _, n -> n }, ByteArray(64))
        val written = reader.read(0, mem, 4, null)
        assertEquals(4, written)
    }
}
