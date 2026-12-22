package com.github.alondero.nestlin.cheat

import java.util.Collections

internal class CheatEngine {
    private class Configuration(val cheats: List<Cheat>, val byAddress: Array<List<CheatCode>?>?)

    @Volatile
    private var configuration = Configuration(emptyList(), null)

    val cheats: List<Cheat> get() = configuration.cheats

    val active: Boolean get() = configuration.byAddress != null

    fun replace(cheats: List<Cheat>) {
        val snapshot = Collections.unmodifiableList(cheats.toList())
        val enabled = snapshot.filter { it.enabled }.map { it.code }
        val index = if (enabled.isEmpty()) null else arrayOfNulls<List<CheatCode>>(0x10000).also { table ->
            enabled.groupBy { backingAddress(it.address) }.forEach { (address, codes) -> table[address] = codes }
        }
        configuration = Configuration(snapshot, index)
    }

    fun apply(address: Int, original: Byte): Byte {
        val table = configuration.byAddress ?: return original
        if (address !in 0..0xFFFF) return original
        val codes = table[backingAddress(address)] ?: return original
        for (code in codes) {
            if (code.compare == null || code.compare == (original.toInt() and 0xFF)) return code.value.toByte()
        }
        return original
    }

    private fun backingAddress(address: Int): Int = if (address < 0x2000) address and 0x7FF else address
}
