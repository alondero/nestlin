package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.toUnsignedInt

class Mapper22(gamePak: GamePak) : Vrc4(gamePak) {
    override val mapperId: Int = 22

    override var dataBus: Byte = 0

    override fun decodeSubRegister(address: Int): Int {
        return ((address shr 1) and 0x01) or ((address and 0x01) shl 1)
    }

    override fun cpuRead(address: Int): Byte {
        if (address in 0x6000..0x7FFF) return dataBus
        return super.cpuRead(address)
    }

    override fun currentMirroring(): Mapper.MirroringMode {
        return if (mirroringMode == -1) {
            when (gamePak.header.mirroring) {
                Header.Mirroring.HORIZONTAL -> Mapper.MirroringMode.HORIZONTAL
                Header.Mirroring.VERTICAL -> Mapper.MirroringMode.VERTICAL
            }
        } else when (mirroringMode and 0x01) {
            0 -> Mapper.MirroringMode.VERTICAL
            else -> Mapper.MirroringMode.HORIZONTAL
        }
    }

    override fun tickCpuCycle() {}

    override fun isIrqPending(): Boolean = false

    override fun batteryBackedRam(): ByteArray? = null

    override fun ppuRead(address: Int): Byte {
        val a = address and 0x1FFF
        if (chrRom.isEmpty()) return chrMemory.read(a)
        val window = a shr 10
        val page = chrBanks[window] shr 1
        return chrRom[(page * 0x0400 + (a and 0x03FF)) % chrRom.size]
    }

    override fun cpuWrite(address: Int, value: Byte) {
        val v = value.toUnsignedInt()
        if (address in 0x6000..0x7FFF) return
        if (address < 0x8000) return

        val sub = decodeSubRegister(address)
        when (address and 0xF000) {
            0x8000 -> prg0 = v and 0x1F
            0x9000 -> when (sub) {
                0, 1 -> mirroringMode = v and 0x03
                2, 3 -> {}
            }
            0xA000 -> prg1 = v and 0x1F
            in 0xB000..0xE000 -> writeChr(address and 0xF000, sub, v)
            0xF000 -> {}
        }
    }
}