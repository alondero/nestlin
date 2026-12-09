package com.github.alondero.nestlin.compare

import com.google.gson.Gson
import com.google.gson.GsonBuilder

data class EmulatorStateSnapshot(
    val emulator: String,
    val romName: String,
    val frameNumber: Int,
    val cpu: CpuState,
    val ppu: PpuState,
    val cpuRam: IntArray,
    val ppuRegisters: PpuRegisters,
    val oam: IntArray,
    val paletteRam: IntArray,
    val timestamp: Long,
    val chr: IntArray = IntArray(0),
    val mapper: com.github.alondero.nestlin.gamepak.MapperStateSnapshot? = null,
    val nmiCountLastFrame: Int = -1,
    val irqCountLastFrame: Int = -1
) {
    fun toJson(): String = gson.toJson(this)

    companion object {
        val gson: Gson = GsonBuilder()
            .setPrettyPrinting()
            .create()
    }
}

data class CpuState(
    val pc: Int,
    val a: Int,
    val x: Int,
    val y: Int,
    val sp: Int,
    val status: Int,
    val cycleCount: Long
)

data class PpuState(
    val cycle: Int,
    val scanline: Int,
    val frameCount: Int,
    val control: Int,
    val mask: Int,
    val status: Int,
    val vRamAddress: Int
)

data class PpuRegisters(
    val controller: Int,
    val mask: Int,
    val status: Int,
    val oamAddress: Int,
    val oamData: Int,
    val scroll: Int,
    val address: Int,
    val data: Int
)

data class StateDiffResult(
    val match: Boolean,
    val cpuMismatches: List<CpuMismatch>,
    val ppuMismatches: List<PpuMismatch>,
    val memoryMismatches: List<MemoryMismatch>,
    val message: String
)

data class CpuMismatch(
    val field: String,
    val nestlinValue: Int,
    val mesen2Value: Int
) {
    fun format(): String = "  $field: Nestlin=0x${nestlinValue.toString(16).uppercase().padStart(4, '0')} ($nestlinValue), Mesen2=0x${mesen2Value.toString(16).uppercase().padStart(4, '0')} ($mesen2Value)"
}

data class PpuMismatch(
    val field: String,
    val nestlinValue: Int,
    val mesen2Value: Int
) {
    fun format(): String = "  $field: Nestlin=$nestlinValue, Mesen2=$mesen2Value"
}

data class MemoryMismatch(
    val region: String,
    val address: Int,
    val nestlinValue: Int,
    val mesen2Value: Int
) {
    fun format(): String = "  $region[0x${address.toString(16).uppercase().padStart(4, '0')}]: Nestlin=0x${nestlinValue.toString(16).uppercase().padStart(2, '0')}, Mesen2=0x${mesen2Value.toString(16).uppercase().padStart(2, '0')}"
}
