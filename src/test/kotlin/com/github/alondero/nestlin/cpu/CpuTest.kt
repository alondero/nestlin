package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.gamepak.GamePak
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class CpuTest {

    @Test
    fun startsNesTestRomInAutomationByProgramCounter0xC000() {
        val cpu = Cpu(Memory.createWithApu().first).apply {
            this.currentGame = GamePak(TestRoms.nestestBytes())
            this.reset()
            this.finishExecution()
        }

        assertThat(cpu.registers.programCounter, equalTo(0xC000.toSignedShort()))
    }

}
