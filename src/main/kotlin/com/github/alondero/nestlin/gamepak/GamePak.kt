package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.BadHeaderException
import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.toUnsignedInt
import java.util.zip.CRC32

private const val TEST_ROM_CRC = 0x9e179d92
private const val INES_HEADER_SIZE = 16
private const val PRG_BANK_BYTES = 16384
private const val CHR_BANK_BYTES = 8192

class GamePak(data: ByteArray, displayName: String = "") {

    init {
        requireValidHeader(data)
    }

    val header = Header(data.copyOfRange(0, INES_HEADER_SIZE))
    val name: String = displayName
    val programRom: ByteArray
    val chrRom: ByteArray
    val crc: CRC32

    val rawBytes: ByteArray = data.copyOf()

    val region: Region = header.detectedRegion
        ?: forceNtscMappers(header.mapper)
        ?: regionFromName(name)
        ?: Region.NTSC

    private fun forceNtscMappers(mapper: Int): Region? = when (mapper) {
        113 -> Region.NTSC
        else -> null
    }

    init {
        val prgBanks = header.programRomSize.toUnsignedInt()
        val chrBanks = header.chrRomSize.toUnsignedInt()
        programRom = data.copyOfRange(INES_HEADER_SIZE, INES_HEADER_SIZE + PRG_BANK_BYTES * prgBanks)
        chrRom = data.copyOfRange(INES_HEADER_SIZE + programRom.size, INES_HEADER_SIZE + programRom.size + CHR_BANK_BYTES * chrBanks)
        crc = CRC32().apply { update(data)}
    }

    private fun requireValidHeader(data: ByteArray) {
        if (data.size < INES_HEADER_SIZE) {
            throw BadHeaderException(
                "ROM is ${data.size} bytes; iNES header requires at least $INES_HEADER_SIZE bytes"
            )
        }
        if (data[0] != 0x4E.toByte() || data[1] != 0x45.toByte() ||
            data[2] != 0x53.toByte() || data[3] != 0x1A.toByte()) {
            throw BadHeaderException(
                "Missing iNES header magic \"NES\\x1A\" (got bytes " +
                    "${data[0].toUnsignedInt()}, ${data[1].toUnsignedInt()}, " +
                    "${data[2].toUnsignedInt()}, ${data[3].toUnsignedInt()})"
            )
        }
        val prgBanks = data[4].toUnsignedInt()
        val chrBanks = data[5].toUnsignedInt()
        if (prgBanks == 0) {
            throw BadHeaderException(
                "Header declares 0 PRG banks (iNES byte 4 = 0); every NES cartridge must have " +
                    "at least one 16KB PRG bank mapped at 0x8000-0xFFFF"
            )
        }
        val declaredPrgBytes = prgBanks.toLong() * PRG_BANK_BYTES
        val declaredChrBytes = chrBanks.toLong() * CHR_BANK_BYTES
        val availableForPrg = data.size - INES_HEADER_SIZE
        if (declaredPrgBytes > availableForPrg) {
            throw BadHeaderException(
                "Header declares $prgBanks 16KB PRG bank(s) (${declaredPrgBytes} bytes) " +
                    "but ROM is only $data.size bytes ($availableForPrg bytes after the header)"
            )
        }
        val availableForChr = availableForPrg - declaredPrgBytes
        if (declaredChrBytes > availableForChr) {
            throw BadHeaderException(
                "Header declares $chrBanks 8KB CHR bank(s) (${declaredChrBytes} bytes) " +
                    "but only $availableForChr bytes remain in the ROM after the header and PRG"
            )
        }
    }

    fun isTestRom() = crc.value == TEST_ROM_CRC

    fun createMapper(): Mapper = when (header.mapper) {
        0 -> Mapper0(this)
        1 -> Mapper1(this)
        2 -> Mapper2(this)
        3 -> Mapper3(this)
        4 -> Mapper4(this)
        5 -> Mapper5(this)
        7 -> Mapper7(this)
        9 -> Mapper9(this)
        10 -> Mapper10(this)
        11 -> Mapper11(this)
        16 -> Mapper16(this, header.submapper)
        18 -> Mapper18(this)
        19 -> Mapper19(this)
        21 -> Mapper21(this)
        22 -> Mapper22(this)
        23 -> Mapper23(this)
        24 -> Mapper24(this)
        25 -> Mapper25(this)
        26 -> Mapper26(this)
        30 -> Mapper30(this, header.submapper)
        33 -> Mapper33(this)
        34 -> Mapper34(this, header.submapper)
        64 -> Mapper64(this)
        65 -> Mapper65(this)
        66 -> Mapper66(this)
        68 -> Mapper68(this)
        69 -> Mapper69(this)
        71 -> Mapper71(this)
        113 -> Mapper113(this)
        119 -> Mapper119(this)
        153 -> Mapper153(this)
        206 -> Mapper206(this)
        228 -> Mapper228(this)
        else -> throw UnsupportedOperationException("Mapper ${header.mapper} not implemented")
    }

    override fun toString(): String {
        return "ROM Size: ${programRom.size}, VROM Size: ${chrRom.size}\nMapper: ${header.mapper}\nCRC32: ${crc.value}"
    }

    companion object {
        private val ntscMarkers = listOf("(usa", "(u)", "(japan", "(j)", "(jp", "(world", "(ntsc", "(brazil")
        private val palMarkers = listOf(
            "(europe", "(e)", "(eur", "(pal", "(australia", "(france", "(germany",
            "(italy", "(spain", "(sweden", "(netherlands", "(uk", "(scandinavia"
        )

        fun regionFromName(name: String): Region? {
            val lower = name.lowercase()
            if (ntscMarkers.any { lower.contains(it) }) return Region.NTSC
            if (palMarkers.any { lower.contains(it) }) return Region.PAL
            return null
        }
    }
}

class Header(headerData: ByteArray) {

    val programRomSize = headerData[4]
    val programRamSize = headerData[8]
    val chrRomSize = headerData[5]

    val isNes20: Boolean = (headerData[7].toUnsignedInt() and 0x0C) == 0x08

    val mapper: Int = (headerData[6].toUnsignedInt() ushr 4) or
        (headerData[7].toUnsignedInt() and 0xF0) or
        (if (isNes20) ((headerData[8].toUnsignedInt() and 0x0F) shl 8) else 0)
    val mirroring: Mirroring = if (headerData[6].toUnsignedInt() and 0x01 == 0) Mirroring.HORIZONTAL else Mirroring.VERTICAL
    val hasBattery: Boolean = headerData[6].toUnsignedInt() and 0x02 != 0

    val byte6Flags: Int = headerData[6].toUnsignedInt() and 0x0F

    val fourScreen: Boolean = headerData[6].toUnsignedInt() and 0x08 != 0

    val submapper: Int = if (isNes20) (headerData[8].toUnsignedInt() ushr 4) and 0x0F else 0

    val detectedRegion: Region? = when {
        isNes20 -> when (headerData[12].toUnsignedInt() and 0x03) {
            0 -> Region.NTSC
            1 -> Region.PAL
            3 -> Region.PAL
            else -> null
        }
        (headerData[9].toUnsignedInt() and 0x01) != 0 -> Region.PAL
        else -> null
    }

    enum class Mirroring {
        HORIZONTAL, VERTICAL
    }

}
