package com.github.alondero.nestlin.log

import com.github.alondero.nestlin.Memory
import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class LoggerTest {

    @Test
    fun `C3 trace formats DCP indirect X with the resolved pointer and value`() {
        val memory = Memory.createWithApu().first
        val cpu = Cpu(memory)
        cpu.registers.programCounter = 0x0201.toSignedShort()
        cpu.registers.indexX = 2
        memory[0x0200] = 0xC3.toSignedByte()
        memory[0x0201] = 0x45.toSignedByte()
        memory[0x0047] = 0x34
        memory[0x0048] = 0x12
        memory[0x1234] = 0xEB.toSignedByte()

        val output = ByteArrayOutputStream()
        val originalOut = System.out
        try {
            System.setOut(PrintStream(output))
            Logger().cpuTick(0x0200.toSignedShort(), 0xC3, cpu)
        } finally {
            System.setOut(originalOut)
        }

        assertTrue(output.toString().contains("*DCP (\$45,X) @ 47 = 1234 = EB"), output.toString())
    }
}
