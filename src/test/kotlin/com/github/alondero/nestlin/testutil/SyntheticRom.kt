package com.github.alondero.nestlin.testutil

import kotlin.random.Random

object SyntheticRom {
    val BATCHED_MAPPERS = listOf(0, 1, 2, 3, 4, 7, 11, 66, 71, 206)

    fun image(
        id: Int,
        seed: Int,
        chrRam: Boolean = false,
        program: (ByteArray, Random) -> Unit = { bytes, random -> random.nextBytes(bytes) },
    ): ByteArray = testRom {
        val random = Random(seed)
        mapper = id
        verticalMirroring = seed and 1 != 0
        prgKb = if (id == 0 || id == 3) 32 else 128
        chrKb = when {
            chrRam -> 0
            id == 0 -> 8
            else -> 32
        }
        program(prg, random)
        random.nextBytes(chr)
    }
}
