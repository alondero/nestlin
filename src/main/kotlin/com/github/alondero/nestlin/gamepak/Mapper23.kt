package com.github.alondero.nestlin.gamepak

class Mapper23(gamePak: GamePak) : Vrc4(gamePak) {
    override val mapperId: Int = 23
    override fun decodeSubRegister(address: Int): Int {
        val f = address and 0x03
        val e = (address shr 2) and 0x03
        return f or e
    }
}
