package com.github.alondero.nestlin

import com.github.alondero.nestlin.cpu.Cpu
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.hasSize
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class MemoryOamDmaTest {

    @Test
    fun `OAM DMA halts the CPU for 513 cycles`() {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)

        for (i in 0 until 256) {
            memory[0x0100 + i] = i.toSignedByte()
        }

        assertThat(cpu.workCyclesLeft, equalTo(0))

        memory[0x4014] = 0x01.toSignedByte()

        assertThat(
            "OAM DMA must halt the CPU for 513 cycles; got ${cpu.workCyclesLeft}",
            cpu.workCyclesLeft,
            equalTo(513)
        )

        repeat(513) { cpu.tick() }

        for (i in 0 until 256) {
            val oamByte = memory.ppuAddressedMemory.objectAttributeMemory[i].toUnsignedInt()
            val expected = if ((i and 0x03) == 2) i and 0xE3 else i
            assertThat("OAM[$i]", oamByte, equalTo(expected))
        }
    }

    @Test
    fun `multiple DMAs in a row each halt the CPU independently`() {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)

        for (i in 0 until 256) {
            memory[0x0200 + i] = i.toSignedByte()
        }
        memory[0x4014] = 0x02.toSignedByte()
        assertThat(cpu.workCyclesLeft, equalTo(513))

        repeat(513) { cpu.tick() }
        assertThat(cpu.workCyclesLeft, equalTo(0))

        for (i in 0 until 256) {
            memory[0x0300 + i] = (0xFF - i).toSignedByte()
        }
        memory[0x4014] = 0x03.toSignedByte()
        assertThat(cpu.workCyclesLeft, equalTo(514))
    }

    @Test
    fun `OAM DMA preserves the current OAMADDR and wraps through OAM zero`() {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)

        for (i in 0 until 256) {
            memory[0x0400 + i] = (i xor 0x80).toSignedByte()
        }

        memory[0x2003] = 0x04.toSignedByte()
        Assertions.assertEquals(0x04.toSignedByte(), memory.ppuAddressedMemory.oamAddress)

        memory[0x4014] = 0x04.toSignedByte()
        repeat(cpu.workCyclesLeft) { cpu.tick() }

        assertThat(memory.ppuAddressedMemory.oamAddress, equalTo(0x04.toSignedByte()))

        for (i in 0 until 4) {
            val oam = memory.ppuAddressedMemory.objectAttributeMemory[i].toUnsignedInt()
            Assertions.assertNotEquals(
                (i xor 0x80) and 0xE3, oam,
                "OAM[$i] must not be overwritten when DMA starts at OAMADDR=$04"
            )
        }
        for (i in 0 until 252) {
            val oam = memory.ppuAddressedMemory.objectAttributeMemory[4 + i].toUnsignedInt()
            val expected = if ((i and 0x03) == 2) (i xor 0x80) and 0xE3 else (i xor 0x80) and 0xFF
            assertThat("OAM[${4 + i}]", oam, equalTo(expected))
        }
        for (i in 0 until 4) {
            val src = 252 + i
            val oam = memory.ppuAddressedMemory.objectAttributeMemory[i].toUnsignedInt()
            val expected = if (i and 0x03 == 2) (src xor 0x80) and 0xE3 else (src xor 0x80) and 0xFF
            assertThat("OAM wrap[$i]", oam, equalTo(expected))
        }
    }

    @Test
    fun `OAM DMA takes 514 cycles on odd cycle-count parity and 513 on even`() {
        run {
            val (memory, _) = Memory.createWithApu()
            val cpu = Cpu(memory)
            for (i in 0 until 256) memory[0x0500 + i] = i.toSignedByte()
            Assertions.assertEquals(0, cpu.cycleCount and 1, "cycle parity setup")
            memory[0x4014] = 0x05.toSignedByte()
            assertThat(cpu.workCyclesLeft, equalTo(513))
            repeat(513) { cpu.tick() }
            assertThat(cpu.workCyclesLeft, equalTo(0))
        }

        run {
            val (memory, _) = Memory.createWithApu()
            val cpu = Cpu(memory)
            for (i in 0 until 256) memory[0x0500 + i] = i.toSignedByte()
            cpu.tick()
            Assertions.assertEquals(1, cpu.cycleCount and 1, "cycle parity setup (odd)")
            memory[0x4014] = 0x05.toSignedByte()
            assertThat(cpu.workCyclesLeft, equalTo(514))
            repeat(514) { cpu.tick() }
            assertThat(cpu.workCyclesLeft, equalTo(0))
        }
    }

    @Test
    fun `PPU ticksElapsed continues to advance while the CPU is halted for OAM DMA`() {
        val (memory, apu) = Memory.createWithApu()
        val cpu = Cpu(memory)
        val ppu = com.github.alondero.nestlin.ppu.Ppu(memory)

        for (i in 0 until 256) memory[0x0600 + i] = i.toSignedByte()
        memory[0x4014] = 0x06.toSignedByte()
        val beforeDmaCycles = ppu.ticksElapsed
        repeat(50) {
            cpu.tick()
            repeat(3) { ppu.tick() }
            apu.tick()
        }
        val afterDmaCycles = ppu.ticksElapsed
        Assertions.assertTrue(
            afterDmaCycles - beforeDmaCycles > 0,
            "PPU must continue ticking during OAM DMA; advanced ${afterDmaCycles - beforeDmaCycles}"
        )
    }

    @Test
    fun `OAM DMA issues source reads in ascending order and writes OAM in alternating ticks`() {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)
        val busLog = mutableListOf<Memory.CpuBusAccess>()
        memory.cpuBusObserver = { busLog.add(it) }

        for (i in 0 until 256) memory[0x0700 + i] = i.toSignedByte()

        memory[0x4014] = 0x07.toSignedByte()
        val totalCycles = cpu.workCyclesLeft
        repeat(totalCycles) { cpu.tick() }
        memory.cpuBusObserver = null

        val sourceReads = busLog
            .filter { it.operation == Memory.CpuBusOperation.READ && (it.address and 0xFF00) == 0x0700 }
            .map { it.address }
        val oamWrites = busLog
            .filter { it.operation == Memory.CpuBusOperation.WRITE && it.address == 0x2004 }

        assertThat(sourceReads, hasSize(equalTo(256)))
        for (i in 0 until 256) {
            assertThat("source read $i", sourceReads[i], equalTo(0x0700 + i))
        }

        assertThat(oamWrites, hasSize(equalTo(256)))

        val rwEvents = busLog
            .filter { (it.operation == Memory.CpuBusOperation.READ && (it.address and 0xFF00) == 0x0700) ||
                      (it.operation == Memory.CpuBusOperation.WRITE && it.address == 0x2004) }
            .map { if (it.operation == Memory.CpuBusOperation.READ) 'R' else 'W' }
        val firstRead = rwEvents.indexOfFirst { it == 'R' }
        Assertions.assertTrue(firstRead >= 0, "must see at least one source read")
        for (i in 0 until 256) {
            val pos = firstRead + 2 * i
            Assertions.assertEquals('R', rwEvents[pos], "expected source read at event $pos")
            Assertions.assertEquals('W', rwEvents[pos + 1], "expected OAM write at event ${pos + 1}")
        }
    }

    @Test
    fun `OAM DMA source reads do not occur synchronously inside the 4014 write`() {
        val (memory, _) = Memory.createWithApu()
        Cpu(memory)
        for (i in 0 until 256) memory[0x0800 + i] = i.toSignedByte()

        val busLog = mutableListOf<Memory.CpuBusAccess>()
        memory.cpuBusObserver = { busLog.add(it) }
        memory[0x4014] = 0x08.toSignedByte()
        memory.cpuBusObserver = null

        val sourceReads = busLog.count {
            it.operation == Memory.CpuBusOperation.READ && (it.address and 0xFF00) == 0x0800
        }
        val oamWrites = busLog.count {
            it.operation == Memory.CpuBusOperation.WRITE && it.address == 0x2004
        }
        Assertions.assertEquals(0, sourceReads, "no source reads should happen during the $4014 write")
        Assertions.assertEquals(0, oamWrites, "no OAM writes should happen during the $4014 write")
    }

    @Test
    fun `save and load during OAM DMA resumes at the same byte and phase`() {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)
        for (i in 0 until 256) memory[0x0900 + i] = i.toSignedByte()

        memory[0x4014] = 0x09.toSignedByte()
        val totalCycles = cpu.workCyclesLeft

        val mid = totalCycles / 2
        repeat(mid) { cpu.tick() }

        val cpuSnapshot = java.io.ByteArrayOutputStream().also {
            cpu.saveState(java.io.DataOutputStream(it))
        }.toByteArray()
        val ppuSnapshot = java.io.ByteArrayOutputStream().also {
            memory.ppuAddressedMemory.saveState(java.io.DataOutputStream(it))
        }.toByteArray()

        val (memory2, _) = Memory.createWithApu()
        val cpu2 = Cpu(memory2)
        for (i in 0 until 256) memory2[0x0900 + i] = i.toSignedByte()
        memory2.ppuAddressedMemory.loadState(
            java.io.DataInputStream(java.io.ByteArrayInputStream(ppuSnapshot))
        )
        cpu2.loadState(
            java.io.DataInputStream(java.io.ByteArrayInputStream(cpuSnapshot)),
            com.github.alondero.nestlin.SaveState.VERSION
        )

        Assertions.assertTrue(cpu2.executionInFlight, "reloaded CPU must still be in OAM DMA")
        Assertions.assertTrue(cpu2.workCyclesLeft > 0, "reloaded CPU must still have cycles left")

        repeat(cpu2.workCyclesLeft) { cpu2.tick() }
        for (i in 0 until 256) {
            val expected = if ((i and 0x03) == 2) i and 0xE3 else i
            assertThat(
                "OAM[$i] after resume",
                memory2.ppuAddressedMemory.objectAttributeMemory[i].toUnsignedInt(),
                equalTo(expected)
            )
        }
    }

    @Test
    fun `OAM DMA can be stalled mid-transfer by an external arbiter (DMC seam)`() {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)
        for (i in 0 until 256) memory[0x0A00 + i] = i.toSignedByte()

        memory[0x4014] = 0x0A.toSignedByte()
        val totalCycles = cpu.workCyclesLeft

        repeat(10) { cpu.tick() }
        val oamBytesBeforeStall = (0 until 256).count {
            memory.ppuAddressedMemory.objectAttributeMemory[it].toUnsignedInt() != 0xFF
        }

        val arbiter = object : com.github.alondero.nestlin.DmaArbiter {
            override val dmcReadInProgress: Boolean get() = true
        }
        memory.dmaArbiter = arbiter

        repeat(50) { cpu.tick() }
        val oamBytesAfterStall = (0 until 256).count {
            memory.ppuAddressedMemory.objectAttributeMemory[it].toUnsignedInt() != 0xFF
        }
        Assertions.assertEquals(
            oamBytesBeforeStall, oamBytesAfterStall,
            "DMA get phase must be stalled while arbiter reports DMC in progress"
        )

        memory.dmaArbiter = DmaArbiter.NONE
        repeat(totalCycles * 2) { cpu.tick() }
        for (i in 0 until 256) {
            val expected = if ((i and 0x03) == 2) i and 0xE3 else i
            assertThat("OAM[$i] after release", memory.ppuAddressedMemory.objectAttributeMemory[i].toUnsignedInt(), equalTo(expected))
        }
    }

    @Test
    fun `OAM DMA source reads respect CPU-bus mirroring and APU-side register reads`() {
        val (memory, _) = Memory.createWithApu()
        val cpu = Cpu(memory)
        memory[0x0000] = 0x42.toSignedByte()
        for (i in 0 until 256) memory[0x0100 + i] = if (i == 0) 0xAA.toSignedByte() else i.toSignedByte()
        memory[0x4014] = 0x00.toSignedByte()
        repeat(cpu.workCyclesLeft) { cpu.tick() }
        assertThat(
            memory.ppuAddressedMemory.objectAttributeMemory[0].toUnsignedInt() and 0xE3,
            equalTo(0x42)
        )
    }
}
