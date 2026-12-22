package com.github.alondero.nestlin.testutil

import kotlin.random.Random

object SyntheticRom {
    private const val HEADER = 16

    val BATCHED_MAPPERS = listOf(0, 1, 2, 3, 4, 7, 11, 66, 71, 206)

    fun image(mapper: Int, seed: Int, chrRam: Boolean = false, prg: (ByteArray, Random) -> Unit = { bytes, random -> random.nextBytes(bytes) }): ByteArray {
        val random = Random(seed)
        val prgBanks = if (mapper == 0 || mapper == 3) 2 else 8
        val chrBanks = when {
            chrRam -> 0
            mapper == 0 -> 1
            else -> 4
        }
        val program = ByteArray(prgBanks * 0x4000)
        prg(program, random)
        val rom = ByteArray(HEADER + program.size + chrBanks * 0x2000)
        byteArrayOf('N'.code.toByte(), 'E'.code.toByte(), 'S'.code.toByte(), 0x1A).copyInto(rom)
        rom[4] = prgBanks.toByte()
        rom[5] = chrBanks.toByte()
        rom[6] = ((mapper and 0x0F) shl 4 or (seed and 1)).toByte()
        rom[7] = (mapper and 0xF0).toByte()
        program.copyInto(rom, HEADER)
        random.nextBytes(chrBanks * 0x2000).copyInto(rom, HEADER + program.size)
        return rom
    }
}
