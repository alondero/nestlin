package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.cpu.ProcessorStatus
import com.github.alondero.nestlin.cpu.Registers
import com.github.alondero.nestlin.ppu.Ppu
import com.github.alondero.nestlin.toUnsignedInt
import com.github.alondero.nestlin.ui.FrameListener
import java.nio.file.Paths

object KirbyInstructionTracer {

    data class PpuWrite(
        val instructionCount: Int,
        val pc: Int,
        val address: Int,
        val value: Int
    )

    fun traceInstructions(romPath: String, maxInstructions: Int = 2000): InstructionTraceResult {
        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(Paths.get(romPath))
        }

        val cpu = nestlin.cpu
        var instructionCount = 0
        val instructionLog = mutableListOf<InstructionEntry>()
        val ppuWrites = mutableListOf<PpuWrite>()
        var nmiCount = 0

        nestlin.addFrameListener(object : FrameListener {
            override fun frameUpdated(frame: com.github.alondero.nestlin.ppu.Frame) {
            }
        })


        nestlin.powerReset()

        val maxCycles = maxInstructions * 6
        var cycleCount = 0

        try {
            val runningField = nestlin.javaClass.getDeclaredField("running")
            runningField.isAccessible = true

            while (runningField.getBoolean(nestlin) && instructionCount < maxInstructions) {
                for (i in 0 until 3) nestlin.ppu.tick()
                nestlin.apu.tick()
                nestlin.cpu.tick()

                cycleCount++

                val workCyclesField = cpu.javaClass.getDeclaredField("workCyclesLeft")
                workCyclesField.isAccessible = true
                val workCycles = workCyclesField.getInt(cpu)

                if (workCycles <= 0) {
                    val pcField = cpu.javaClass.getDeclaredField("registers")
                    pcField.isAccessible = true
                    val registers = pcField.get(cpu) as Registers

                    val pc = registers.programCounter.toUnsignedInt()

                    val memory = nestlin.memory
                    val opcode = memory[pc].toUnsignedInt()

                    instructionLog.add(InstructionEntry(
                        sequence = instructionCount,
                        pc = pc,
                        opcode = opcode
                    ))

                    instructionCount++
                }

                if (cycleCount >= maxCycles) break
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return InstructionTraceResult(
            instructions = instructionLog,
            ppuWrites = ppuWrites,
            totalInstructions = instructionCount,
            totalCycles = cycleCount,
            nmiCount = nmiCount
        )
    }

    data class InstructionEntry(
        val sequence: Int,
        val pc: Int,
        val opcode: Int
    )

    data class InstructionTraceResult(
        val instructions: List<InstructionEntry>,
        val ppuWrites: List<PpuWrite>,
        val totalInstructions: Int,
        val totalCycles: Int,
        val nmiCount: Int
    )
}