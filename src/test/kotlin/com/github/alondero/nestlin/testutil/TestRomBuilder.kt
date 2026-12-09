package com.github.alondero.nestlin.testutil

import com.github.alondero.nestlin.gamepak.GamePak

class TestRomBuilder {

    var mapper: Int = 0

    var submapper: Int? = null

    var battery: Boolean = false

    var verticalMirroring: Boolean = false

    var fourScreen: Boolean = false

    var prgKb: Int = 16
        set(value) {
            require(value > 0 && value % 16 == 0) {
                "prgKb must be a positive multiple of 16 (iNES byte 4 counts 16KB units), got $value"
            }
            require(value / 16 <= 0xFF) { "prgKb/16 must fit one header byte, got ${value / 16} units" }
            field = value
            prg = ByteArray(value * 1024)
        }

    var chrKb: Int = 8
        set(value) {
            require(value >= 0 && value % 8 == 0) {
                "chrKb must be a non-negative multiple of 8 (iNES byte 5 counts 8KB units), got $value"
            }
            require(value / 8 <= 0xFF) { "chrKb/8 must fit one header byte, got ${value / 8} units" }
            field = value
            chr = ByteArray(value * 1024)
        }

    var prg: ByteArray = ByteArray(prgKb * 1024)
        private set

    var chr: ByteArray = ByteArray(chrKb * 1024)
        private set

    fun stampPrgBanks(windowKb: Int) = stampBanks(prg, windowKb, "PRG")

    fun fillPrg(value: Byte) {
        java.util.Arrays.fill(prg, value)
    }

    fun fillChr(value: Byte) {
        java.util.Arrays.fill(chr, value)
    }

    fun stampChrBanks(windowKb: Int) = stampBanks(chr, windowKb, "CHR")

    private fun stampBanks(data: ByteArray, windowKb: Int, label: String) {
        require(windowKb > 0) { "windowKb must be positive" }
        val windowBytes = windowKb * 1024
        require(data.isNotEmpty()) { "$label is empty — set ${label.lowercase()}Kb before stamping" }
        require(data.size % windowBytes == 0) {
            "$label size ${data.size} is not a multiple of the ${windowKb}KB stamp window"
        }
        for (bank in 0 until data.size / windowBytes) {
            data[bank * windowBytes] = (bank and 0xFF).toByte()
        }
    }

    fun resetVector(address: Int) {
        require(address in 0..0xFFFF) { "reset vector must be a 16-bit address, got $address" }
        prg[prg.size - 4] = (address and 0xFF).toByte()
        prg[prg.size - 3] = ((address shr 8) and 0xFF).toByte()
    }

    fun build(): ByteArray {
        require(mapper in 0..0xFFF) { "mapper must be 0..4095, got $mapper" }
        submapper?.let { require(it in 0..15) { "submapper must be 0..15, got $it" } }
        val nes20 = submapper != null || mapper > 0xFF

        val header = ByteArray(16)
        header[0] = 'N'.code.toByte()
        header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte()
        header[3] = 0x1A
        header[4] = (prgKb / 16).toByte()
        header[5] = (chrKb / 8).toByte()
        header[6] = (((mapper and 0x0F) shl 4) or
            (if (battery) 0x02 else 0x00) or
            (if (fourScreen) 0x08 else 0x00) or
            (if (verticalMirroring) 0x01 else 0x00)).toByte()
        header[7] = ((mapper and 0xF0) or (if (nes20) 0x08 else 0x00)).toByte()
        if (nes20) {
            header[8] = ((((submapper ?: 0) and 0x0F) shl 4) or ((mapper shr 8) and 0x0F)).toByte()
        }
        return header + prg + chr
    }

    fun buildGamePak(displayName: String = "testrom.nes"): GamePak = GamePak(build(), displayName)
}

fun testRom(block: TestRomBuilder.() -> Unit): ByteArray = TestRomBuilder().apply(block).build()

fun testGamePak(block: TestRomBuilder.() -> Unit): GamePak = TestRomBuilder().apply(block).buildGamePak()

fun spinLoopRom(): ByteArray = testRom {
    prgKb = 16
    chrKb = 0
    prg[0x0000] = 0x4C.toByte()
    prg[0x0001] = 0x00.toByte()
    prg[0x0002] = 0xC0.toByte()
    prg[0x3FFC] = 0x00.toByte()
    prg[0x3FFD] = 0xC0.toByte()
}
