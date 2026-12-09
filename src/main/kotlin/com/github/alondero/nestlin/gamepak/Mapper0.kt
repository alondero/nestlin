package com.github.alondero.nestlin.gamepak

class Mapper0(private val gamePak: GamePak) : Mapper {

    private val programRom = gamePak.programRom
    private val chrRom = gamePak.chrRom
    private val prgBankCount = programRom.size / 0x4000

    override fun cpuRead(address: Int): Byte {
        return when {
            prgBankCount == 1 -> programRom[(address - 0x8000) and 0x3FFF]
            else -> programRom[(address - 0x8000) and 0x7FFF]
        }
    }

    override fun cpuWrite(address: Int, value: Byte) {
    }

    override fun ppuRead(address: Int): Byte {
        if (chrRom.isEmpty()) return 0
        return chrRom[address and 0x1FFF]
    }

    override fun ppuWrite(address: Int, value: Byte) {
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return when (gamePak.header.mirroring) {
            Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
            Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
        }
    }
}
