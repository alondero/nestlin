package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.SyntheticRom
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import kotlin.random.Random

class BankWindowsTest {

    @TestFactory
    fun `windows read the same bytes as the mapper after any register writes`(): List<DynamicTest> =
        SyntheticRom.BATCHED_MAPPERS.flatMap { id ->
            listOf(false, true).filterNot { it && id in listOf(3, 206) }.map { chrRam ->
                DynamicTest.dynamicTest("mapper $id chrRam=$chrRam") { compare(id, chrRam) }
            }
        }

    @Test
    fun `mapper 4 subclasses stay on the reference core`() {
        for (id in listOf(64, 119)) {
            assertNull(GamePak(SyntheticRom.image(id, 1), "synthetic").createMapper().bankWindows(), "mapper $id")
        }
    }

    private fun compare(id: Int, chrRam: Boolean) {
        val mapper = GamePak(SyntheticRom.image(id, id * 2 + 1, chrRam), "synthetic").createMapper()
        val windows = assertNotNull(mapper.bankWindows()).let { requireNotNull(mapper.bankWindows()) }
        val random = Random(id)
        repeat(3_000) { step ->
            repeat(if (id == 1) 5 else 1) {
                mapper.tickCpuCycle()
                mapper.tickCpuCycle()
                val register = if (random.nextInt(4) == 0) 0x8000 + random.nextInt(0x8000) else 0x8000 + random.nextInt(8) * 0x1000 + random.nextInt(2)
                val value = if (id == 1) random.nextInt(2) else random.nextInt(0x100)
                mapper.cpuWrite(register, value.toByte())
            }
            if (chrRam) mapper.ppuWrite(random.nextInt(0x2000), random.nextInt(0x100).toByte())
            for (slot in 0 until BankWindows.PRG_SLOTS) {
                val within = random.nextInt(BankWindows.PRG_SLOT_SIZE)
                assertEquals(
                    mapper.cpuRead(0x8000 + slot * BankWindows.PRG_SLOT_SIZE + within),
                    windows.prgData[windows.prgOffset(slot) + within],
                    "PRG slot $slot+$within at step $step",
                )
            }
            for (page in 0 until BankWindows.CHR_PAGES) {
                val within = random.nextInt(BankWindows.CHR_PAGE_SIZE)
                assertEquals(
                    mapper.ppuRead(page * BankWindows.CHR_PAGE_SIZE + within),
                    windows.chrData[windows.chrOffset(page) + within],
                    "CHR page $page+$within at step $step",
                )
            }
        }
    }
}
