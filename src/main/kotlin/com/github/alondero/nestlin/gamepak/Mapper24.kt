package com.github.alondero.nestlin.gamepak

class Mapper24(gamePak: GamePak) : Vrc6(gamePak) {
    override val mapperId: Int = 24
    override fun decodeSubRegister(address: Int): Int = address and 0x03
}
