package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.toUnsignedInt
import com.github.alondero.nestlin.ui.FrameListener
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class Mapper64RealGameBootTest {

    private fun klaxRom(): Path {
        val override = System.getenv("NESTLIN_KLAX_ROM")
        if (override != null && override.isNotBlank()) return Paths.get(override)
        return Paths.get("S:/Media/Nintendo NES/Games/Klax (USA) (Unl).nes")
    }

    private fun skullAndCrossbonesRom(): Path {
        val override = System.getenv("NESTLIN_SKULL_AND_CROSSBONES_ROM")
        if (override != null && override.isNotBlank()) return Paths.get(override)
        return Paths.get("S:/Media/Nintendo NES/Games/Skull & Crossbones (USA) (Unl).nes")
    }

    private fun roadRunnerRom(): Path {
        val override = System.getenv("NESTLIN_ROAD_RUNNER_ROM")
        if (override != null && override.isNotBlank()) return Paths.get(override)
        return Paths.get("S:/Media/Nintendo NES/Games/Road Runner (USA) (Unl).nes")
    }

    private fun bootIndicatesProgress(rom: Path, label: String) {
        assumeTrue(Files.exists(rom), "$label ROM not found at $rom")

        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(rom)
        }
        nestlin.powerReset()
        val mapper = nestlin.memory.mapper as Mapper64
        val ppuAddrMem = nestlin.ppu.memory.ppuAddressedMemory

        val prgBankHistory = mutableListOf<Int>()
        val chrBankHistory = mutableListOf<Int>()
        val maskHistory = mutableListOf<Int>()
        val instructionCountAtStart = nestlin.cpu.getInstructionCount()
        var lastSeenInstructionCount = instructionCountAtStart
        var frameCount = 0
        val maxFrames = 600
        val earlyFrameCutoff = 240

        nestlin.addFrameListener(object : FrameListener {
            override fun frameUpdated(f: Frame) {
                val snap = mapper.snapshot()
                prgBankHistory += snap.banks["prgBank6"] ?: -1
                chrBankHistory += snap.banks["chrBankR0"] ?: -1
                maskHistory += ppuAddrMem.mask.register.toUnsignedInt()
                lastSeenInstructionCount = nestlin.cpu.getInstructionCount()
                if (++frameCount >= maxFrames) nestlin.stop()
            }
        })
        nestlin.start()

        val totalInstructions = lastSeenInstructionCount - instructionCountAtStart

        val earlyPrg = prgBankHistory.take(earlyFrameCutoff).toSet()
        val earlyChr = chrBankHistory.take(earlyFrameCutoff).toSet()
        val earlyMask = maskHistory.take(earlyFrameCutoff)
        val earlyRendering = earlyMask.any { (it and 0x18) != 0 }
        val earlyInstructions = (totalInstructions * earlyFrameCutoff) / maxFrames

        val lateStart = (maxFrames - 60).coerceAtLeast(0)
        val lateMask = if (maskHistory.size > lateStart) maskHistory.subList(lateStart, maskHistory.size) else maskHistory
        val lateRendering = lateMask.any { (it and 0x18) != 0 }
        val latePrg = if (prgBankHistory.size > lateStart) prgBankHistory.subList(lateStart, prgBankHistory.size).toSet() else prgBankHistory.toSet()
        val lateChr = if (chrBankHistory.size > lateStart) chrBankHistory.subList(lateStart, chrBankHistory.size).toSet() else chrBankHistory.toSet()

        val progress = "$label: PRG banks [early=$earlyPrg late=$latePrg]; " +
            "CHR banks [early=$earlyChr late=$lateChr]; " +
            "rendering [early=$earlyRendering late=$lateRendering]; " +
            "total instructions (600 frames): $totalInstructions"
        println(progress)

        val mapperWired = earlyChr.size > 1 || earlyChr.contains(0).not() ||
            earlyPrg.size > 1 || earlyPrg.contains(0).not()
        Assertions.assertTrue(mapperWired,
            "$label mapper appears unwired (no PRG or CHR banking in the first 240 frames). ($progress)")
        Assertions.assertTrue(earlyRendering,
            "$label never enabled PPU rendering in the first 240 frames — title screen did not appear. ($progress)")
        Assertions.assertTrue(earlyInstructions > 200_000,
            "$label barely ran in the first 240 frames — boot is stuck. ($progress)")

        Assertions.assertTrue(lateRendering,
            "$label PPU rendering is OFF in the last 60 frames — the game has stopped rendering " +
            "(Klax corruption / Road Runner crash regression). ($progress)")
        Assertions.assertTrue(totalInstructions > 1_000_000,
            "$label only ran $totalInstructions instructions in 600 frames — game has stalled. ($progress)")
    }

    @Test
    fun `klax boots and stays stable for 600 frames`() {
        bootIndicatesProgress(klaxRom(), "Klax")
    }

    @Test
    fun `skull and crossbones boots and stays stable for 600 frames`() {
        bootIndicatesProgress(skullAndCrossbonesRom(), "Skull & Crossbones")
    }

    @Test
    fun `road runner boots and stays stable for 600 frames`() {
        bootIndicatesProgress(roadRunnerRom(), "Road Runner")
    }
}
