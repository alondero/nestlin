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

    override fun bankWindows(): BankWindows? = windows

    private val emptyChr = ByteArray(0x2000)

    private val windows = object : BankWindows {
        override val prgData: ByteArray get() = programRom
        override val chrData: ByteArray get() = if (chrRom.isEmpty()) emptyChr else chrRom
        override fun prgOffset(slot: Int): Int = if (prgBankCount == 1) (slot and 1) * 0x2000 else slot * 0x2000
        override fun chrOffset(page: Int): Int = page * 0x400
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
