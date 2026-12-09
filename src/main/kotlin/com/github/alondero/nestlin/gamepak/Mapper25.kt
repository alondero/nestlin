package com.github.alondero.nestlin.gamepak

class Mapper25(gamePak: GamePak) : Vrc4(gamePak) {
    override val mapperId: Int = 25
    override fun decodeSubRegister(address: Int): Int {
        val b = ((address shr 1) and 0x01) or ((address and 0x01) shl 1)
        val d = ((address shr 3) and 0x01) or ((address shr 1) and 0x02)
        return b or d
    }
}
