package com.github.alondero.nestlin.gamepak

class Mapper21(gamePak: GamePak) : Vrc4(gamePak) {
    override val mapperId: Int = 21
    override fun decodeSubRegister(address: Int): Int {
        val a = (address shr 1) and 0x03
        val c = (address shr 6) and 0x03
        return a or c
    }
}
