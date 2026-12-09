package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class OpcodeCMPTest {

    val cpu = Cpu(Memory.createWithApu().first)

    init {
        with(cpu) {
            reset()
            finishExecution()
            registers.programCounter = 0x0000.toSignedShort()
            memory[0x0000] = 0xC9.toSignedByte()
        }
    }

    @Test
    fun compareWhereAccumulatorGreater() {
        with(cpu) {
            memory[0x0001] = -25
            registers.accumulator = 57
            executeNext()

            with(processorStatus) {
                assertThat(negative, equalTo(false))
                assertThat(carry, equalTo(false))
                assertThat(zero, equalTo(false))
            }
        }
    }

    @Test
    fun compareWhereAccumulatorLessThan() {
        with(cpu) {
            memory[0x0001] = 0
            registers.accumulator = 0x80.toSignedByte()
            executeNext()

            with(processorStatus) {
                assertThat(negative, equalTo(true))
                assertThat(carry, equalTo(true))
                assertThat(zero, equalTo(false))
            }
        }
    }

}

class OpcodePLATest() {
    val cpu = Cpu(Memory.createWithApu().first)

    init {
        with(cpu) {
            reset()
            finishExecution()
            registers.programCounter = 0x0000.toSignedShort()
            memory[0x0000] = 0x68.toSignedByte()
        }
    }

    @Test
    fun pullingAValueFromStackSetsStatus() {
        with(cpu) {
            memory[0x0101] = 0xED.toSignedByte()
            registers.stackPointer = 0x00.toSignedByte()
            executeNext()

            with(registers) {
                assertThat(accumulator, equalTo(0xED.toSignedByte()))
                assertThat(stackPointer, equalTo(1.toSignedByte()))
            }

            with(processorStatus) {
                assertThat(zero, equalTo(false))
                assertThat(negative, equalTo(true))
            }
        }
    }
}

class OpcodeJSRTest() {
    val cpu = Cpu(Memory.createWithApu().first)

    init {
        with(cpu) {
            reset()
            finishExecution()
            registers.programCounter = 0x0237.toSignedShort()
            memory[0x0237] = 0x20.toSignedByte()
            registers.stackPointer = 0x80.toSignedByte()
        }
    }

    @Test
    fun setsCorrectValuesInMemoryOnJSR() {
        with (cpu) {
            executeNext()

            assertThat(memory[0x180], equalTo(0x02.toSignedByte()))
            assertThat(memory[0x17F], equalTo(0x39.toSignedByte()))
        }
    }
}
