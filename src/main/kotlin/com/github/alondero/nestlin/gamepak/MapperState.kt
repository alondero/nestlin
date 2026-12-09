package com.github.alondero.nestlin.gamepak

data class MapperStateSnapshot(
    val mapperId: Int,
    val type: String,
    val banks: Map<String, Int>,
    val registers: Map<String, Int>,
    val irqState: Map<String, Any>?,
    val chrRam: ByteArray?,
    val prgRam: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as MapperStateSnapshot

        if (mapperId != other.mapperId) return false
        if (type != other.type) return false
        if (banks != other.banks) return false
        if (registers != other.registers) return false
        if (irqState != other.irqState) return false
        if (!chrRam.contentEquals(other.chrRam)) return false
        if (!prgRam.contentEquals(other.prgRam)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = mapperId
        result = 31 * result + type.hashCode()
        result = 31 * result + banks.hashCode()
        result = 31 * result + registers.hashCode()
        result = 31 * result + (irqState?.hashCode() ?: 0)
        result = 31 * result + (chrRam?.contentHashCode() ?: 0)
        result = 31 * result + (prgRam?.contentHashCode() ?: 0)
        return result
    }
}

interface MapperState {
    fun snapshot(): MapperStateSnapshot
}
