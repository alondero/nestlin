package com.github.alondero.nestlin.cpu

import com.github.alondero.nestlin.*
import com.github.alondero.nestlin.cpu.opcode.Opcodes
import com.github.alondero.nestlin.cpu.opcode.Kil
import com.github.alondero.nestlin.gamepak.GamePak
import com.github.alondero.nestlin.log.Logger
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInput
import java.io.DataInputStream
import java.io.DataOutput
import java.io.DataOutputStream

class Cpu(
    var memory: Memory,
    val interruptController: InterruptController = defaultInterruptController(memory),
) : StallSource
{
    init {
        memory.stallSource = this
    }

    var currentGame: GamePak? = null
    private var _workCyclesLeft = 0
    private var _nmiCount = 0
    private var _irqCount = 0
    private var _pageBoundaryFlag = false
    private var _cycleCount = 0
    private val _registers = Registers()
    private val _processorStatus = ProcessorStatus()
    private var _idle = false
    private var logger: Logger? = null
    private val opcodes = Opcodes
    private val instructionState = MicrocodedInstruction(this)
    private var activeInstruction = false
    private val interruptState = MicrocodedInterrupt(this)
    private var activeInterrupt = false
    private val resetState = MicrocodedReset(this)
    private var activeReset = false
    private var oamDmaActive = false
    private var oamDmaPage = 0
    private var oamDmaDummyCycles = 0
    private var oamDmaIndex = 0
    private var oamDmaReading = true
    private var oamDmaBuffer: Byte = 0
    private var genericStallCycles = 0

    var workCyclesLeft: Int
        get() = _workCyclesLeft
        set(value) { _workCyclesLeft = value }

    var pageBoundaryFlag: Boolean
        get() = _pageBoundaryFlag
        set(value) { _pageBoundaryFlag = value }

    var idle: Boolean
        get() = _idle
        set(value) { _idle = value }

    val registers: Registers
        get() = _registers

    val processorStatus: ProcessorStatus
        get() = _processorStatus

    val nmiCount: Int
        get() = _nmiCount

    val irqCount: Int
        get() = _irqCount

    internal fun incrementNmiCount() { _nmiCount++ }

    internal fun incrementIrqCount() { _irqCount++ }

    val cycleCount: Int
        get() = _cycleCount

    internal val executionInFlight: Boolean
        get() = activeInstruction || activeInterrupt || activeReset ||
            oamDmaActive || genericStallCycles > 0

    internal val readyForBatch: Boolean
        get() = !executionInFlight && _workCyclesLeft <= 0 && logger == null &&
            instructionTrace == null && !traceAfterVBlank

    internal val oamDmaCyclesLeft: Int
        get() = if (oamDmaActive && oamDmaIndex == 0 && oamDmaReading) oamDmaDummyCycles + 512 else 0

    internal val oamDmaSourcePage: Int get() = oamDmaPage

    internal fun completeOamDma(cycles: Int, lastByte: Byte) {
        _cycleCount += cycles
        oamDmaDummyCycles = 0
        oamDmaIndex = 256
        oamDmaReading = true
        oamDmaBuffer = lastByte
        oamDmaActive = false
        _workCyclesLeft = 0
    }

    internal fun commitBatch(cycles: Int, instructions: Int) {
        _cycleCount += cycles
        instructionCount += instructions
    }

    fun getCurrentPc(): Short = registers.programCounter

    private val resetSequenceCycles = 7

    fun reset() {
        memory.clear()
        beginResetSequence(powerOn = true)
    }

    fun softReset() {
        beginResetSequence(powerOn = false)
    }

    private fun beginResetSequence(powerOn: Boolean) {
        _workCyclesLeft = 0
        activeInstruction = false
        activeInterrupt = false
        oamDmaActive = false
        oamDmaPage = 0
        oamDmaDummyCycles = 0
        oamDmaIndex = 0
        oamDmaReading = true
        oamDmaBuffer = 0
        genericStallCycles = 0
        _idle = false
        _nmiCount = 0
        _irqCount = 0
        if (powerOn) {
            _processorStatus.reset()
            _registers.reset()
        }
        currentGame?.let { memory.readCartridge(it) }
        resetState.begin()
        activeReset = true
        _workCyclesLeft = resetSequenceCycles
    }

    fun enableLogging() {
        logger = Logger()
    }

    private var instructionCount = 0
    private var traceAfterVBlank = false
    private var instructionTrace: MutableList<Pair<Int, Int>>? = null
    private var maxTraceInstructions = 0

    fun getInstructionCount() = instructionCount

    fun enableInstructionTrace(maxInstructions: Int = 0): MutableList<Pair<Int, Int>> {
        instructionTrace = mutableListOf()
        maxTraceInstructions = maxInstructions
        return instructionTrace!!
    }

    fun disableInstructionTrace() {
        instructionTrace = null
        maxTraceInstructions = 0
    }

    fun tick() {
        memory.mapper?.tickCpuCycle()

        var resetSequenceCompletedThisTick = false
        try {
            if (activeReset) {
                if (resetState.isComplete) {
                    resetState.completeNow()
                } else {
                    resetState.step()
                }
                if (_workCyclesLeft > 0) _workCyclesLeft--
                if (resetState.isComplete) {
                    activeReset = false
                    _workCyclesLeft = 0
                    resetSequenceCompletedThisTick = true
                    if (currentGame?.isTestRom() == true) _registers.activateAutomationMode()
                }
                return
            }

            if (oamDmaActive) {
                when {
                    oamDmaDummyCycles > 0 -> {
                        memory[registers.programCounter.toUnsignedInt()]
                        oamDmaDummyCycles--
                    }
                    oamDmaReading -> {
                        if (!memory.dmaArbiter.dmcReadInProgress) {
                            oamDmaBuffer = memory[(oamDmaPage shl 8) or oamDmaIndex]
                            oamDmaReading = false
                        }
                    }
                    else -> {
                        memory[0x2004] = oamDmaBuffer
                        oamDmaReading = true
                        oamDmaIndex++
                    }
                }
                if (_workCyclesLeft > 0) _workCyclesLeft--
                if (oamDmaIndex == 256) {
                    oamDmaActive = false
                    _workCyclesLeft = 0
                }
                return
            }

            if (genericStallCycles > 0) {
                memory[registers.programCounter.toUnsignedInt()]
                genericStallCycles--
                _workCyclesLeft = genericStallCycles
                return
            }

            if (activeInterrupt) {
                interruptState.step()
                if (_workCyclesLeft > 0) _workCyclesLeft--
                if (interruptState.isComplete) {
                    activeInterrupt = false
                    _workCyclesLeft = 0
                }
                return
            }

            if (activeInstruction) {
                instructionState.step()
                if (_workCyclesLeft > 0) _workCyclesLeft--
                if (instructionState.isComplete) {
                    activeInstruction = false
                    if (!oamDmaActive && genericStallCycles == 0) _workCyclesLeft = 0
                }
                return
            }

            if (readyForNextInstruction()) {
                when (interruptController.pendingInterrupt(idle, processorStatus.interruptDisable)) {
                    InterruptKind.NMI -> {
                        interruptController.acknowledge(InterruptKind.NMI)
                        interruptState.begin(InterruptKind.NMI)
                        activeInterrupt = true
                        idle = false
                        interruptState.step()
                        workCyclesLeft = 6
                        return
                    }
                    InterruptKind.IRQ -> {
                        interruptController.acknowledge(InterruptKind.IRQ)
                        interruptState.begin(InterruptKind.IRQ)
                        activeInterrupt = true
                        idle = false
                        interruptState.step()
                        workCyclesLeft = 6
                        return
                    }
                    null -> {
                    }
                }

                if (idle) return

                val initialPC = registers.programCounter
                val opcodeVal = readByteAtPC().toUnsignedInt()
                if (traceAfterVBlank && instructionCount < 50) {
                    println("[CPU] PC=$${String.format("%04X", initialPC.toInt())}, opcode=$${String.format("%02X", opcodeVal)}")
                }
                instructionCount++

                instructionTrace?.let { trace ->
                    if (maxTraceInstructions <= 0 || trace.size < maxTraceInstructions) {
                        trace.add(Pair(initialPC.toUnsignedInt(), opcodeVal))
                    }
                }

                val opcode = opcodes[opcodeVal] ?: throw UnhandledOpcodeException(opcodeVal)
                pageBoundaryFlag = false
                logger?.cpuTick(initialPC, opcodeVal, this)
                instructionState.begin(opcodeVal, opcode, initialPC.toUnsignedInt())
                activeInstruction = true
                workCyclesLeft = if (opcode is Kil) 0 else (opcode.cycles - 1).coerceAtLeast(0)
        }

        } finally {
            _cycleCount++
            if (resetSequenceCompletedThisTick) {
                _cycleCount = 0
            }
        }
    }

    override fun stallFor(cycles: Int): Boolean {
        if (nextCycleIsWrite()) return false
        val effectiveCycles = if (oamDmaActive) OAM_OVERLAPPED_DMC_STALL_CYCLES else cycles
        genericStallCycles = effectiveCycles
        _workCyclesLeft = effectiveCycles
        return true
    }

    private fun nextCycleIsWrite(): Boolean = when {
        oamDmaActive -> false
        activeInterrupt -> interruptState.nextStepIsWrite()
        activeInstruction -> instructionState.nextStepIsWrite()
        else -> false
    }

    override fun startOamDma(page: Int) {
        val dummyCycles = 1 + (_cycleCount and 1)
        oamDmaActive = true
        oamDmaPage = page and 0xFF
        oamDmaDummyCycles = dummyCycles
        oamDmaIndex = 0
        oamDmaReading = true
        oamDmaBuffer = 0
        _workCyclesLeft = dummyCycles + 512
    }

    fun saveState(out: DataOutput, version: Int = SaveState.VERSION) {
        out.writeByte(_registers.stackPointer.toInt())
        out.writeByte(_registers.accumulator.toInt())
        out.writeByte(_registers.indexX.toInt())
        out.writeByte(_registers.indexY.toInt())
        out.writeShort(_registers.programCounter.toInt())
        out.writeByte(_processorStatus.asByte().toInt())
        if (version < 13) out.writeBoolean(false)
        out.writeInt(_workCyclesLeft)
        out.writeBoolean(_pageBoundaryFlag)
        out.writeBoolean(_idle)
        out.writeInt(0)
        if (version >= 9) {
            out.writeInt(_cycleCount)
            out.writeBoolean(activeInstruction)
            if (activeInstruction) instructionState.save(out)
            out.writeBoolean(activeInterrupt)
            if (activeInterrupt) interruptState.save(out)
            out.writeInt(genericStallCycles)
            out.writeBoolean(oamDmaActive)
            if (oamDmaActive) {
                out.writeByte(oamDmaPage)
                out.writeByte(oamDmaDummyCycles)
                out.writeShort(oamDmaIndex)
                out.writeBoolean(oamDmaReading)
                out.writeByte(oamDmaBuffer.toInt())
            }
            if (version >= 10) {
                out.writeBoolean(activeReset)
                if (activeReset) resetState.save(out)
            }
        }
    }

    fun loadState(input: DataInput, version: Int = SaveState.VERSION) {
        val backup = ByteArrayOutputStream()
        saveState(DataOutputStream(backup))
        try {
            loadStateInternal(input, version)
        } catch (e: Exception) {
            loadStateInternal(DataInputStream(ByteArrayInputStream(backup.toByteArray())))
            throw e
        }
    }

    private fun loadStateInternal(input: DataInput, version: Int = SaveState.VERSION) {
        _registers.stackPointer = input.readByte()
        _registers.accumulator = input.readByte()
        _registers.indexX = input.readByte()
        _registers.indexY = input.readByte()
        _registers.programCounter = input.readShort()
        _processorStatus.toFlags(input.readByte())
        if (version < 13) input.readBoolean()
        _workCyclesLeft = input.readInt()
        _pageBoundaryFlag = input.readBoolean()
        _idle = input.readBoolean()
        input.readInt()
        if (version >= 9) {
            _cycleCount = input.readInt()
            activeInstruction = input.readBoolean()
            if (activeInstruction) instructionState.load(input, version) { opcodes[it] }
            activeInterrupt = input.readBoolean()
            if (activeInterrupt) interruptState.load(input)
            genericStallCycles = input.readInt()
            oamDmaActive = input.readBoolean()
            if (oamDmaActive) {
                oamDmaPage = input.readUnsignedByte()
                oamDmaDummyCycles = input.readUnsignedByte()
                oamDmaIndex = input.readUnsignedShort()
                oamDmaReading = input.readBoolean()
                oamDmaBuffer = input.readByte()
            }
            if (version >= 10) {
                activeReset = input.readBoolean()
                if (activeReset) resetState.load(input)
            } else {
                activeReset = false
            }
        } else if (version == 8) {
            _cycleCount = input.readInt()
            val legacyInstruction = input.readBoolean()
            if (legacyInstruction) {
                instructionState.discardLegacy(input)
                throw SaveState.IncompatibleSaveStateException(
                    "Version 8 in-flight CPU state used the removed replay journal; save again with version 9"
                )
            }
            activeInstruction = false
            activeInterrupt = input.readBoolean()
            if (activeInterrupt) interruptState.load(input)
            genericStallCycles = input.readInt()
            oamDmaActive = input.readBoolean()
            if (oamDmaActive) {
                oamDmaPage = input.readUnsignedByte()
                oamDmaDummyCycles = input.readUnsignedByte()
                oamDmaIndex = input.readUnsignedShort()
                oamDmaReading = input.readBoolean()
                oamDmaBuffer = input.readByte()
            }
            activeReset = false
        } else {
            _cycleCount = 0
            activeInstruction = false
            activeInterrupt = false
            genericStallCycles = _workCyclesLeft.coerceAtLeast(0)
            oamDmaActive = false
            activeReset = false
        }
    }

    fun push(value: Byte) { memory[0x100 + ((registers.stackPointer--).toUnsignedInt())] = value }
    fun pop() = memory[(0x100 + (++registers.stackPointer).toUnsignedInt())]

    fun readByteAtPC() = memory[registers.programCounter++.toUnsignedInt()]
    fun readShortAtPC() = memory[registers.programCounter++.toUnsignedInt(), registers.programCounter++.toUnsignedInt()]
    fun hasCrossedPageBoundary(previousCounter: Short, programCounter: Short) = (previousCounter.toUnsignedInt() and 0xFF00) != (programCounter.toUnsignedInt() and 0xFF00)

    private fun readyForNextInstruction() = workCyclesLeft <= 0

    companion object {
        private const val OAM_OVERLAPPED_DMC_STALL_CYCLES = 2
    }
}

class Registers(
        var stackPointer: Byte = 0,
        var accumulator: Byte = 0,
        var indexX: Byte = 0,
        var indexY: Byte = 0,
        var programCounter: Short = 0
) {
    fun reset() {
        stackPointer = 0
        accumulator = 0
        indexX = 0
        indexY = 0
    }

    fun activateAutomationMode() {
        programCounter = 0xc000.toSignedShort()
    }
}

class ProcessorStatus(
        var carry: Boolean = false,
        var zero: Boolean = true,
        var interruptDisable: Boolean = true,
        var decimalMode: Boolean = false,
        var overflow: Boolean = false,
        var negative: Boolean = false
) {
    fun reset() {
        carry = false
        zero = false
        interruptDisable = true
        decimalMode = false
        overflow = false
        negative = false
    }

    fun asByte() =
        ((if (negative) (1 shl 7) else 0) or
         (if (overflow) (1 shl 6) else 0) or
         (1 shl 5) or
         (if (decimalMode) (1 shl 3) else 0) or
         (if (interruptDisable) (1 shl 2) else 0) or
         (if (zero) (1 shl 1) else 0) or
         (if (carry) 1 else 0)).toSignedByte()

    fun asSoftwarePushByte() = (asByte().toUnsignedInt() or 0x10).toSignedByte()

    fun asInterruptPushByte() = (asByte().toUnsignedInt() and 0xEF).toSignedByte()

    fun toFlags(status: Byte) {
        carry = status.isBitSet(0)
        zero = status.isBitSet(1)
        interruptDisable = status.isBitSet(2)
        decimalMode = status.isBitSet(3)
        overflow = status.isBitSet(6)
        negative = status.isBitSet(7)
    }

    fun resolveZeroAndNegativeFlags(result: Byte) {
        zero = (result.toUnsignedInt() == 0)
        negative = (result.toUnsignedInt() and 0xFF).toSignedByte().isBitSet(7)
    }
}
