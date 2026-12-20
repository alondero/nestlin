package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.cpu.opcode.Opcodes
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.util.Locale

class OpcodeDispatchCompletenessTest {

    @Test
    fun `indexed dispatch preserves every opcode object`() {
        for (code in 0..0xFF) {
            assertSame(Opcodes.map[code], Opcodes[code], String.format(Locale.ROOT, "opcode 0x%02X", code))
        }
    }

    @Test
    fun `out of byte range lookup remains unmapped without wrapping`() {
        for (code in listOf(Int.MIN_VALUE, -256, -1, 256, 511, Int.MAX_VALUE)) {
            assertNull(Opcodes[code], "opcode $code")
        }
    }

    @Test
    fun `dispatch table covers every one of the 256 opcode byte values`() {
        val mapped = Opcodes.map.keys.toSet()
        assertThat(
            "Opcodes.map size — if this changes, the test was wrong about the baseline",
            mapped.size, equalTo(256),
        )
    }

    @Test
    fun `no opcode byte value is unmapped`() {
        val mapped = Opcodes.map.keys.toSet()
        val unmapped = (0..0xFF).filter { it !in mapped }.toSet()
        assertThat(unmapped, equalTo(emptySet()))
    }

}
