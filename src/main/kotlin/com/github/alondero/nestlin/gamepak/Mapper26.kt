package com.github.alondero.nestlin.gamepak

class Mapper26(gamePak: GamePak) : Vrc6(gamePak) {
    override val mapperId: Int = 26
    override fun decodeSubRegister(address: Int): Int =
        ((address and 0x01) shl 1) or ((address and 0x02) ushr 1)
}
