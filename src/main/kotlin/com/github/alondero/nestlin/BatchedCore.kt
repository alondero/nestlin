package com.github.alondero.nestlin

import com.github.alondero.nestlin.cpu.NesInterruptController
import com.github.alondero.nestlin.gamepak.BankWindows
import com.github.alondero.nestlin.gamepak.Mapper
import com.github.alondero.nestlin.gamepak.ScanlineCounter
import com.github.alondero.nestlin.input.InputDevice

internal class BatchedCore(private val nes: Nestlin) {
    private val cpu = nes.cpu
    private val ppu = nes.ppu
    private val apu = nes.apu
    private val memory = nes.memory
    private val registers = memory.ppuAddressedMemory
    private val ram = memory.internalRam

    private lateinit var mapper: Mapper
    private lateinit var windows: BankWindows
    private var scanlineCounter: ScanlineCounter? = null
    private var prg = ByteArray(0)
    private val prgSlots = IntArray(BankWindows.PRG_SLOTS)

    private var now = 0
    private var ppuCycles = 0
    private var apuCycles = 0
    private var mapperCycles = 0
    private var budget = 0
    private var horizon = 0
    private var statusChange = 0
    private var lullEnd = 0
    private var ppuEvent = 0
    private var apuEvent = 0
    private var nmiLine = false
    private var irqLine = false
    private var interruptLine = false
    private var instructions = 0
    private var bailed = false

    private var a = 0
    private var x = 0
    private var y = 0
    private var sp = 0
    private var pc = 0
    private var carry = 0
    private var zero = 0
    private var negative = 0
    private var overflow = 0
    private var decimal = false
    private var interruptDisable = false
    private var idle = false
    private var branchCrossed = false

    private var loopTarget = -1
    private var loopChanged = false
    private var loopReadsStatus = false
    private var loopStart = 0
    private var loopInstructions = 0
    private var loopRegisters = 0
    private var loopFlags = 0

    fun advance(maxCycles: Int): Int {
        val frame = ppu.completedFrames
        var done = 0
        while (done < maxCycles) {
            if (enterBatch()) {
                done += runBatch(minOf(maxCycles - done, MAX_BATCH))
                if (done >= maxCycles) return done
            } else {
                val transferred = batchOamDma(maxCycles - done)
                if (transferred > 0) {
                    done += transferred
                    continue
                }
            }
            do {
                nes.stepCpuCycle()
                done++
                if (ppu.completedFrames != frame) return done
            } while (done < maxCycles && cpu.executionInFlight && cpu.oamDmaCyclesLeft == 0)
        }
        return done
    }

    private fun hardwareSupportsBatching(): Boolean {
        if (!nes.config.batchedExecution) return false
        val current = memory.mapper ?: return false
        val currentWindows = current.bankWindows() ?: return false
        if (memory.cpuBusObserver != null || memory.cheatEngine.active || registers.debugLogStatusReads) return false
        if (memory.dmaArbiter !== DmaArbiter.NONE || memory.stallSource !== cpu) return false
        mapper = current
        windows = currentWindows
        return true
    }

    private fun enterBatch(): Boolean {
        if (!cpu.readyForBatch || !hardwareSupportsBatching()) return false
        val interrupts = cpu.interruptController as? NesInterruptController ?: return false
        if (interrupts.nmiArmed || !interrupts.hasStandardWiring(registers)) return false
        scanlineCounter = windows.scanlineCounter
        return refreshWindows()
    }

    private fun refreshWindows(): Boolean {
        prg = windows.prgData
        for (slot in prgSlots.indices) {
            val offset = windows.prgOffset(slot)
            if (offset < 0 || offset + BankWindows.PRG_SLOT_SIZE > prg.size) return false
            prgSlots[slot] = offset
        }
        return ppu.usesBankWindows(windows)
    }

    private fun batchOamDma(limit: Int): Int {
        val cycles = cpu.oamDmaCyclesLeft
        if (cycles == 0 || cycles > limit || !hardwareSupportsBatching() || !refreshWindows()) return 0
        val page = cpu.oamDmaSourcePage
        if (page in 0x20..0x7F) return 0
        val dots = dotsIn(cycles)
        if (dots >= ppu.dotsUntilFrameEnd() || apu.cyclesUntilDmcFetch() <= cycles) return 0
        if (ppu.isRendering && !(ppu.inVBlankLull && dots < ppu.dotsUntilPreRender())) return 0
        val address = page shl 8
        for (offset in 0..0xFF) registers[4] = directByte(address + offset).toByte()
        memory.dataBus = registers.openBus
        advancePpu(cycles)
        apu.advance(cycles)
        windows.advanceCpuCycles(cycles)
        cpu.completeOamDma(cycles, registers.openBus)
        return cycles
    }

    private fun dotsIn(cycles: Int): Int = (nes.ppuDotCredit + cycles * ppu.region.ppuDotsPerCpuTimes10) / 10

    private fun advancePpu(cycles: Int) {
        val credit = nes.ppuDotCredit + cycles * ppu.region.ppuDotsPerCpuTimes10
        nes.ppuDotCredit = credit % 10
        ppu.advance(credit / 10)
    }

    private fun syncPpu(cycles: Int) {
        if (cycles > ppuCycles) {
            advancePpu(cycles - ppuCycles)
            ppuCycles = cycles
        }
    }

    private fun syncApu(cycles: Int) {
        if (cycles > apuCycles) {
            apu.advance(cycles - apuCycles)
            apuCycles = cycles
        }
    }

    private fun syncMapper(cycles: Int) {
        if (cycles > mapperCycles) {
            windows.advanceCpuCycles(cycles - mapperCycles)
            mapperCycles = cycles
        }
    }

    private fun cycleOfDot(dots: Int): Int {
        if (dots == Int.MAX_VALUE) return Int.MAX_VALUE
        val rate = ppu.region.ppuDotsPerCpuTimes10
        return ppuCycles - 1 + (dots * 10 - nes.ppuDotCredit + rate - 1) / rate
    }

    private fun cycleOfApuTick(origin: Int, ticks: Int): Int =
        if (ticks == Int.MAX_VALUE) Int.MAX_VALUE else origin + ticks - 1

    private fun schedulePpu() {
        lullEnd = if (ppu.inVBlankLull) cycleOfDot(ppu.dotsUntilPreRender()) else 0
        statusChange = cycleOfDot(ppu.dotsUntilStatusChange())
        var event = minOf(
            cycleOfDot(ppu.dotsUntilVBlank()),
            cycleOfDot(ppu.dotsUntilFrameEnd()) - LONGEST_INSTRUCTION,
        )
        val clocks = scanlineCounter?.clocksUntilIrq() ?: Int.MAX_VALUE
        if (clocks != Int.MAX_VALUE) event = minOf(event, cycleOfDot(ppu.dotsUntilA12Clocks(clocks)))
        ppuEvent = event
        updateHorizon()
    }

    private fun scheduleApu() {
        val fetch = apu.cyclesUntilDmcFetch()
        apuEvent = cycleOfApuTick(apuCycles, apu.cyclesUntilFrameIrq())
        if (fetch != Int.MAX_VALUE) apuEvent = minOf(apuEvent, cycleOfApuTick(apuCycles, fetch) - LONGEST_INSTRUCTION)
        updateHorizon()
    }

    private fun updateHorizon() {
        horizon = minOf(budget, ppuEvent, apuEvent)
    }

    private fun sampleInterruptLines() {
        nmiLine = registers.nmiPending()
        irqLine = apu.isIrqPending() || mapper.isIrqPending()
        interruptLine = nmiLine || irqLine
    }

    private fun mustStopBefore(cycle: Int): Boolean =
        cycleOfDot(ppu.dotsUntilFrameEnd()) - LONGEST_INSTRUCTION <= cycle ||
            apu.cyclesUntilDmcFetch().let { it != Int.MAX_VALUE && cycleOfApuTick(apuCycles, it) - LONGEST_INSTRUCTION <= cycle }

    private fun runBatch(cycles: Int): Int {
        now = 0
        ppuCycles = 0
        apuCycles = 0
        mapperCycles = 0
        instructions = 0
        budget = cycles
        bailed = false
        loopTarget = -1
        if (mustStopBefore(0)) return 0
        loadRegisters()
        schedulePpu()
        scheduleApu()
        sampleInterruptLines()
        while (true) {
            if (now >= horizon) {
                if (now >= budget || mustStopBefore(now)) break
                syncPpu(now + 1)
                syncApu(now + 1)
                schedulePpu()
                scheduleApu()
                sampleInterruptLines()
                loopTarget = -1
            }
            if (interruptLine && (nmiLine || !interruptDisable)) break
            if (idle) {
                now = maxOf(now + 1, minOf(horizon, budget))
                continue
            }
            if (!executableAddress(pc)) break
            execute()
            if (bailed) break
        }
        return leaveBatch()
    }

    private fun executableAddress(address: Int): Boolean =
        address in 0x8000..0xFFF0 || address < 0x1FF0

    private fun leaveBatch(): Int {
        val insideCycle = ppuCycles > now || apuCycles > now
        val target = if (insideCycle) now + 1 else now
        syncPpu(target)
        syncApu(target)
        syncMapper(now)
        storeRegisters()
        cpu.commitBatch(now, instructions)
        if (insideCycle) {
            cpu.tick()
            now++
        }
        return now
    }

    private fun loadRegisters() {
        val source = cpu.registers
        a = source.accumulator.toUnsignedInt()
        x = source.indexX.toUnsignedInt()
        y = source.indexY.toUnsignedInt()
        sp = source.stackPointer.toUnsignedInt()
        pc = source.programCounter.toUnsignedInt()
        val status = cpu.processorStatus
        carry = if (status.carry) 1 else 0
        zero = if (status.zero) 0 else 1
        negative = if (status.negative) 0x80 else 0
        overflow = if (status.overflow) 1 else 0
        decimal = status.decimalMode
        interruptDisable = status.interruptDisable
        idle = cpu.idle
        branchCrossed = cpu.pageBoundaryFlag
    }

    private fun storeRegisters() {
        val target = cpu.registers
        target.accumulator = a.toByte()
        target.indexX = x.toByte()
        target.indexY = y.toByte()
        target.stackPointer = sp.toByte()
        target.programCounter = pc.toShort()
        val status = cpu.processorStatus
        status.carry = carry != 0
        status.zero = zero == 0
        status.negative = negative and 0x80 != 0
        status.overflow = overflow != 0
        status.decimalMode = decimal
        status.interruptDisable = interruptDisable
        cpu.idle = idle
        cpu.pageBoundaryFlag = branchCrossed
    }

    private fun directByte(address: Int): Int =
        if (address >= 0x8000) prg[prgSlots[(address shr 13) and 3] + (address and 0x1FFF)].toInt() and 0xFF
        else ram[address and 0x7FF].toInt() and 0xFF

    private fun fetch(): Int = directByte(pc++)

    private fun read(address: Int): Int {
        val value = if (address >= 0x8000 || address < 0x2000) directByte(address) else readDevice(address)
        now++
        return value
    }

    private fun write(address: Int, value: Int) {
        if (address < 0x2000) {
            val index = address and 0x7FF
            val byte = value.toByte()
            if (ram[index] != byte) {
                ram[index] = byte
                loopChanged = true
            }
        } else {
            writeDevice(address, value)
        }
        now++
    }

    private fun readDevice(address: Int): Int {
        when {
            address < 0x4000 && address and 7 == 2 -> return readStatus()
            address < 0x4000 -> accessPpu { memory[address] }
            address < 0x4020 -> {
                loopChanged = true
                if (address == 0x4016) return readPort(address, memory.port1)
                if (address == 0x4017) return readPort(address, memory.port2)
                syncApu(now + 1)
                val value = memory[address].toUnsignedInt()
                scheduleApu()
                sampleInterruptLines()
                return value
            }
        }
        return if (address < 0x4000) lastDeviceByte else memory[address].toUnsignedInt()
    }

    private fun readPort(address: Int, device: InputDevice): Int {
        if (device.readObservesPpu) {
            syncPpu(now + 1)
            schedulePpu()
            sampleInterruptLines()
        }
        return memory[address].toUnsignedInt()
    }

    private var lastDeviceByte = 0

    private inline fun accessPpu(access: () -> Byte) {
        loopChanged = true
        if (now >= lullEnd) syncPpu(now + 1)
        lastDeviceByte = access().toUnsignedInt()
        if (now >= lullEnd || scanlineCounter != null) {
            schedulePpu()
            sampleInterruptLines()
        }
    }

    private fun readStatus(): Int {
        if (now >= statusChange) {
            syncPpu(now + 1)
            schedulePpu()
            sampleInterruptLines()
            loopChanged = true
        }
        loopReadsStatus = true
        if (!registers.statusReadIsIdempotent()) loopChanged = true
        val value = registers[2].toUnsignedInt()
        nmiLine = registers.nmiPending()
        interruptLine = nmiLine || irqLine
        return value
    }

    private fun writeDevice(address: Int, value: Int) {
        loopChanged = true
        val byte = value.toByte()
        when {
            address < 0x4000 -> {
                accessPpu {
                    memory[address] = byte
                    byte
                }
                nmiLine = registers.nmiPending()
                interruptLine = nmiLine || irqLine
            }
            address < 0x4020 -> {
                syncApu(now + 1)
                memory[address] = byte
                scheduleApu()
                sampleInterruptLines()
            }
            address < 0x8000 -> memory[address] = byte
            else -> {
                syncPpu(now + 1)
                syncMapper(now + 1)
                memory[address] = byte
                check(refreshWindows()) { "Mapper produced an out-of-range bank window" }
                schedulePpu()
                sampleInterruptLines()
            }
        }
    }

    private fun setZeroNegative(value: Int) {
        zero = value
        negative = value
    }

    private fun push(value: Int) {
        write(0x100 or sp, value)
        sp = (sp - 1) and 0xFF
    }

    private fun pull(): Int {
        sp = (sp + 1) and 0xFF
        return read(0x100 or sp)
    }

    private fun statusByte(): Int = (negative and 0x80) or (overflow shl 6) or 0x20 or
        (if (decimal) 0x08 else 0) or (if (interruptDisable) 0x04 else 0) or
        (if (zero == 0) 0x02 else 0) or carry

    private fun restoreStatus(value: Int) {
        carry = value and 1
        zero = value.inv() and 0x02
        interruptDisable = value and 0x04 != 0
        decimal = value and 0x08 != 0
        overflow = (value shr 6) and 1
        negative = value and 0x80
    }

    private fun bail(length: Int, cycles: Int) {
        pc -= length
        now -= cycles
        instructions--
        bailed = true
    }

    private fun zeroPage(): Int {
        now++
        return fetch()
    }

    private fun zeroPageIndexed(index: Int): Int {
        now += 2
        return (fetch() + index) and 0xFF
    }

    private fun absolute(): Int {
        now += 2
        val low = fetch()
        return low or (fetch() shl 8)
    }

    private fun absoluteRead(index: Int): Int {
        val base = absolute()
        val address = (base + index) and 0xFFFF
        if ((base xor address) and 0xFF00 != 0) read((base and 0xFF00) or (address and 0xFF))
        return address
    }

    private fun indirectXPointer(): Int {
        now += 4
        val pointer = fetch() + x
        return (ram[pointer and 0xFF].toInt() and 0xFF) or ((ram[(pointer + 1) and 0xFF].toInt() and 0xFF) shl 8)
    }

    private fun indirectYPointer(): Int {
        now += 3
        val pointer = fetch()
        return (ram[pointer].toInt() and 0xFF) or ((ram[(pointer + 1) and 0xFF].toInt() and 0xFF) shl 8)
    }

    private fun indirectYRead(): Int {
        val base = indirectYPointer()
        val address = (base + y) and 0xFFFF
        if ((base xor address) and 0xFF00 != 0) read((base and 0xFF00) or (address and 0xFF))
        return address
    }

    private fun store(address: Int, value: Int, length: Int, cycles: Int) {
        if (address == 0x4014 || address == 0x4015) bail(length, cycles) else write(address, value)
    }

    private fun storeIndexed(base: Int, index: Int, value: Int, length: Int, cycles: Int) {
        val address = (base + index) and 0xFFFF
        if (address == 0x4014 || address == 0x4015) {
            bail(length, cycles)
        } else {
            read((base and 0xFF00) or (address and 0xFF))
            write(address, value)
        }
    }

    private fun modify(operation: Int, address: Int, length: Int, cycles: Int) {
        if (address in 0x2000..0x401F) {
            bail(length, cycles)
            return
        }
        val original = read(address)
        if (address < 0x2000) now++ else write(address, original)
        write(address, transform(operation, original))
    }

    private fun modifyIndexed(operation: Int) {
        val base = absolute()
        val address = (base + x) and 0xFFFF
        if (address in 0x2000..0x401F) {
            bail(3, 3)
            return
        }
        read((base and 0xFF00) or (address and 0xFF))
        modify(operation, address, 3, 4)
    }

    private fun transform(operation: Int, original: Int): Int {
        val result = when (operation) {
            ASL -> {
                carry = original shr 7
                (original shl 1) and 0xFF
            }
            ROL -> {
                val rotated = ((original shl 1) or carry) and 0xFF
                carry = original shr 7
                rotated
            }
            LSR -> {
                carry = original and 1
                original shr 1
            }
            ROR -> {
                val rotated = (original shr 1) or (carry shl 7)
                carry = original and 1
                rotated
            }
            INC -> (original + 1) and 0xFF
            else -> (original - 1) and 0xFF
        }
        setZeroNegative(result)
        return result
    }

    private fun load(value: Int): Int {
        setZeroNegative(value)
        return value
    }

    private fun accumulate(value: Int) {
        a = value
        setZeroNegative(value)
    }

    private fun add(value: Int) {
        val sum = a + value + carry
        overflow = ((a xor sum) and (value xor sum) and 0x80) shr 7
        carry = sum shr 8
        accumulate(sum and 0xFF)
    }

    private fun compare(register: Int, value: Int) {
        val difference = register - value
        carry = if (difference >= 0) 1 else 0
        zero = difference
        negative = difference
    }

    private fun testBits(value: Int) {
        zero = value and a
        negative = value
        overflow = (value shr 6) and 1
    }

    private fun branch(taken: Boolean) {
        val offset = fetch().toByte().toInt()
        now++
        if (!taken) return
        val start = pc - 2
        val target = (pc + offset) and 0xFFFF
        branchCrossed = (pc xor target) and 0xFF00 != 0
        now += if (branchCrossed) 2 else 1
        pc = target
        if (target == start) idle = true else if (offset < 0) loopedTo(target)
    }

    private fun jump(target: Int, start: Int) {
        pc = target
        if (target == start) idle = true else if (target < start) loopedTo(target)
    }

    private fun loopedTo(target: Int) {
        val state = a or (x shl 8) or (y shl 16) or (sp shl 24)
        val flags = statusByte() or (if (branchCrossed) 0x100 else 0)
        if (target == loopTarget && !loopChanged && state == loopRegisters && flags == loopFlags) {
            val length = now - loopStart
            val end = if (loopReadsStatus) minOf(horizon, statusChange) else horizon
            val repeats = (end - now - 1) / length
            if (repeats > 0) {
                instructions += repeats * (instructions - loopInstructions)
                now += repeats * length
            }
        }
        loopTarget = target
        loopChanged = false
        loopReadsStatus = false
        loopStart = now
        loopInstructions = instructions
        loopRegisters = state
        loopFlags = flags
    }

    private fun execute() {
        val opcode = fetch()
        now++
        instructions++
        branchCrossed = false
        if (opcode and 3 == 1) executeAccumulator(opcode) else executeOther(opcode)
    }

    private fun executeAccumulator(opcode: Int) {
        if (opcode and 0xE0 == 0x80) {
            storeAccumulator(opcode)
            return
        }
        val value = when ((opcode shr 2) and 7) {
            0 -> read(indirectXPointer())
            1 -> read(zeroPage())
            2 -> {
                now++
                fetch()
            }
            3 -> read(absolute())
            4 -> read(indirectYRead())
            5 -> read(zeroPageIndexed(x))
            6 -> read(absoluteRead(y))
            else -> read(absoluteRead(x))
        }
        when (opcode shr 5) {
            0 -> accumulate(a or value)
            1 -> accumulate(a and value)
            2 -> accumulate(a xor value)
            3 -> add(value)
            5 -> accumulate(value)
            6 -> compare(a, value)
            else -> add(value xor 0xFF)
        }
    }

    private fun storeAccumulator(opcode: Int) {
        when (opcode) {
            0x85 -> write(zeroPage(), a)
            0x95 -> write(zeroPageIndexed(x), a)
            0x8D -> store(absolute(), a, 3, 3)
            0x9D -> storeIndexed(absolute(), x, a, 3, 3)
            0x99 -> storeIndexed(absolute(), y, a, 3, 3)
            0x81 -> store(indirectXPointer(), a, 2, 5)
            0x91 -> storeIndexed(indirectYPointer(), y, a, 2, 4)
            else -> bail(1, 1)
        }
    }

    private fun executeOther(opcode: Int) {
        when (opcode) {
            0x10 -> branch(negative and 0x80 == 0)
            0x30 -> branch(negative and 0x80 != 0)
            0x50 -> branch(overflow == 0)
            0x70 -> branch(overflow != 0)
            0x90 -> branch(carry == 0)
            0xB0 -> branch(carry != 0)
            0xD0 -> branch(zero != 0)
            0xF0 -> branch(zero == 0)

            0xA2 -> { now++; x = load(fetch()) }
            0xA6 -> x = load(read(zeroPage()))
            0xB6 -> x = load(read(zeroPageIndexed(y)))
            0xAE -> x = load(read(absolute()))
            0xBE -> x = load(read(absoluteRead(y)))
            0xA0 -> { now++; y = load(fetch()) }
            0xA4 -> y = load(read(zeroPage()))
            0xB4 -> y = load(read(zeroPageIndexed(x)))
            0xAC -> y = load(read(absolute()))
            0xBC -> y = load(read(absoluteRead(x)))

            0x86 -> write(zeroPage(), x)
            0x96 -> write(zeroPageIndexed(y), x)
            0x8E -> store(absolute(), x, 3, 3)
            0x84 -> write(zeroPage(), y)
            0x94 -> write(zeroPageIndexed(x), y)
            0x8C -> store(absolute(), y, 3, 3)

            0x24 -> testBits(read(zeroPage()))
            0x2C -> testBits(read(absolute()))
            0xE0 -> { now++; compare(x, fetch()) }
            0xE4 -> compare(x, read(zeroPage()))
            0xEC -> compare(x, read(absolute()))
            0xC0 -> { now++; compare(y, fetch()) }
            0xC4 -> compare(y, read(zeroPage()))
            0xCC -> compare(y, read(absolute()))

            0x20 -> jumpToSubroutine()
            0x60 -> returnFromSubroutine()
            0x40 -> returnFromInterrupt()
            0x4C -> {
                val start = pc - 1
                jump(absolute(), start)
            }
            0x6C -> jumpIndirect()
            0x48 -> { now++; push(a) }
            0x08 -> { now++; push(statusByte() or 0x10) }
            0x68 -> { now += 2; accumulate(pull()) }
            0x28 -> { now += 2; restoreStatus(pull()) }

            else -> executeModify(opcode)
        }
    }

    private fun executeModify(opcode: Int) {
        when (opcode) {
            0x06, 0x26, 0x46, 0x66, 0xE6, 0xC6 -> modify(opcode shr 5, zeroPage(), 2, 2)
            0x16, 0x36, 0x56, 0x76, 0xF6, 0xD6 -> modify(opcode shr 5, zeroPageIndexed(x), 2, 3)
            0x0E, 0x2E, 0x4E, 0x6E, 0xEE, 0xCE -> modify(opcode shr 5, absolute(), 3, 3)
            0x1E, 0x3E, 0x5E, 0x7E, 0xFE, 0xDE -> modifyIndexed(opcode shr 5)
            else -> executeImplied(opcode)
        }
    }

    private fun executeImplied(opcode: Int) {
        now++
        when (opcode) {
            0x0A, 0x2A, 0x4A, 0x6A -> a = transform(opcode shr 5, a)
            0xE8 -> x = load((x + 1) and 0xFF)
            0xCA -> x = load((x - 1) and 0xFF)
            0xC8 -> y = load((y + 1) and 0xFF)
            0x88 -> y = load((y - 1) and 0xFF)
            0xAA -> x = load(a)
            0xA8 -> y = load(a)
            0x8A -> accumulate(x)
            0x98 -> accumulate(y)
            0xBA -> x = load(sp)
            0x9A -> sp = x
            0x18 -> carry = 0
            0x38 -> carry = 1
            0x58 -> interruptDisable = false
            0x78 -> interruptDisable = true
            0xB8 -> overflow = 0
            0xD8 -> decimal = false
            0xF8 -> decimal = true
            0xEA -> Unit
            else -> bail(1, 2)
        }
    }

    private fun jumpToSubroutine() {
        val low = fetch()
        now += 2
        push(pc shr 8)
        push(pc and 0xFF)
        pc = low or (directByte(pc) shl 8)
        now++
    }

    private fun returnFromSubroutine() {
        now += 2
        val low = pull()
        val target = (low or (pull() shl 8)) + 1
        read(target and 0xFFFF)
        pc = target and 0xFFFF
    }

    private fun returnFromInterrupt() {
        now += 2
        restoreStatus(pull())
        val low = pull()
        pc = low or (pull() shl 8)
    }

    private fun jumpIndirect() {
        val start = pc - 1
        val pointer = absolute()
        val low = read(pointer)
        jump(low or (read((pointer and 0xFF00) or ((pointer + 1) and 0xFF)) shl 8), start)
    }

    private companion object {
        const val LONGEST_INSTRUCTION = 8
        const val MAX_BATCH = 1_000_000
        const val ASL = 0
        const val ROL = 1
        const val LSR = 2
        const val ROR = 3
        const val INC = 7
    }
}
