package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.gamepak.GamePak
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.containsSubstring
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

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

    @Test
    fun `tick on undocumented opcode does not write to disk but dumpUndocumentedOpcodes does`(
        @TempDir tempDir: Path
    ) {
        val cwdFile = File("undocumented_opcodes.txt")
        val existedBefore = cwdFile.exists()

        val cpu = Cpu(Memory.createWithApu().first).apply {
            reset()
            finishExecution()
            this.memory[0] = 0xCB.toSignedByte()
        }
        val dumpFile = tempDir.resolve("undocumented_opcodes.txt").toFile()

        assertThat(cpu.currentGame?.isTestRom() ?: false, equalTo(false))

        repeat(10) { cpu.tick() }
        assertThat(
            "tick() must not create a file in the working directory",
            cwdFile.exists() && !existedBefore,
            equalTo(false)
        )
        assertThat("dump target must not exist before dump()", dumpFile.exists(), equalTo(false))

        cpu.dumpUndocumentedOpcodes(dumpFile)

        assertThat(dumpFile.exists(), equalTo(true))
        val content = dumpFile.readText()
        assertThat(content, containsSubstring("Undocumented opcode: 0xCB"))
        assertThat(content, containsSubstring("Found 1 unique undocumented opcodes"))
    }

}
