package com.github.alondero.nestlin.gamepak

interface BankWindows {
    val prgData: ByteArray
    val chrData: ByteArray

    fun prgOffset(slot: Int): Int

    fun chrOffset(page: Int): Int

    val scanlineCounter: ScanlineCounter? get() = null

    fun advanceCpuCycles(cycles: Int) {}

    companion object {
        const val PRG_SLOTS = 4
        const val PRG_SLOT_SIZE = 0x2000
        const val CHR_PAGES = 8
        const val CHR_PAGE_SIZE = 0x400
    }
}
