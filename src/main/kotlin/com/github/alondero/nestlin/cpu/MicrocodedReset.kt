package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.toSignedByte
import com.github.alondero.nestlin.toSignedShort
import com.github.alondero.nestlin.toUnsignedInt
import java.io.DataInput
import java.io.DataOutput

internal class MicrocodedReset(private val cpu: Cpu) {
    private var startPc = 0
    private var initialSp = 0
    private var phase = 0
    private var vectorLow = 0
    var isComplete = false
        private set

    fun begin() {
        startPc = cpu.registers.programCounter.toUnsignedInt()
        initialSp = cpu.registers.stackPointer.toUnsignedInt()
        phase = 0
        vectorLow = 0
        isComplete = false
    }

    fun step() {
        check(!isComplete) { "completed CPU reset sequence stepped again" }
        phase++
        when (phase) {
            1 -> cpu.memory[startPc]
            2 -> cpu.memory[(startPc + 1) and 0xFFFF]
            3 -> {
                cpu.memory[0x100 or initialSp]
                cpu.registers.stackPointer = ((initialSp - 1) and 0xFF).toSignedByte()
            }
            4 -> {
                cpu.memory[0x100 or ((initialSp - 1) and 0xFF)]
                cpu.registers.stackPointer = ((initialSp - 2) and 0xFF).toSignedByte()
            }
            5 -> {
                cpu.memory[0x100 or ((initialSp - 2) and 0xFF)]
                cpu.registers.stackPointer = ((initialSp - 3) and 0xFF).toSignedByte()
            }
            6 -> vectorLow = cpu.memory[0xFFFC].toUnsignedInt()
            7 -> completeNow()
        }
    }

    fun completeNow() {
        val vectorHigh = cpu.memory[0xFFFD].toUnsignedInt()
        cpu.registers.programCounter = (vectorLow or (vectorHigh shl 8)).toSignedShort()
        cpu.processorStatus.interruptDisable = true
        cpu.registers.stackPointer = ((initialSp - 3) and 0xFF).toSignedByte()
        isComplete = true
    }

    fun save(out: DataOutput) {
        out.writeShort(startPc)
        out.writeByte(initialSp)
        out.writeByte(phase)
        out.writeByte(vectorLow)
    }

    fun load(input: DataInput) {
        startPc = input.readUnsignedShort()
        initialSp = input.readUnsignedByte()
        phase = input.readUnsignedByte()
        vectorLow = input.readUnsignedByte()
        isComplete = phase == 7
    }
}
