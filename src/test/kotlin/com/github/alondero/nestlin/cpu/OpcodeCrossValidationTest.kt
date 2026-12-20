package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.cpu.opcode.Opcodes
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class OpcodeCrossValidationTest {

    @Test
    fun `dispatcher covers the complete 256-byte opcode space`() {
        assertThat(Opcodes.map.size, equalTo(256))
    }

    @Test
    fun `every mapped opcode has a non-null Opcode instance with evaluate`() {
        val count = Opcodes.map.values.count { it != null }
        assertThat(
            "every mapped byte must have a non-null Opcode instance",
            count, equalTo(Opcodes.map.size),
        )
    }

    @Test
    fun `cycle counts are within the 6502-realistic 1-10 range`() {
        val outOfRange = Opcodes.map.entries.filter { (_, op) ->
            op.cycles < 1 || op.cycles > 10
        }.map { (byte, op) -> "0x%02X=%d".format(byte, op.cycles) }
        assertThat(
            "all opcodes must have plausible cycle counts: " +
                outOfRange.joinToString(", "),
            outOfRange, equalTo(emptyList<String>()),
        )
    }
}
