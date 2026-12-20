package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Controller.Button
import com.github.alondero.nestlin.toUnsignedInt
import java.security.MessageDigest
import java.util.Base64

object Fm2Format {

    private const val INES_HEADER_SIZE = 16
    private const val TRAINER_SIZE = 512
    private const val PRG_BANK_BYTES = 16384
    private const val CHR_BANK_BYTES = 8192

    private val FM2_LAYOUT: List<Pair<Char, Button>> = listOf(
        'R' to Button.RIGHT,
        'L' to Button.LEFT,
        'D' to Button.DOWN,
        'U' to Button.UP,
        'T' to Button.START,
        'S' to Button.SELECT,
        'B' to Button.B,
        'A' to Button.A,
    )

    fun romChecksum(romImage: ByteArray): String {
        require(romImage.size >= INES_HEADER_SIZE) {
            "iNES header requires at least $INES_HEADER_SIZE bytes (got ${romImage.size})"
        }
        val prgBanks = romImage[4].toUnsignedInt()
        val chrBanks = romImage[5].toUnsignedInt()
        val hasTrainer = romImage[6].toUnsignedInt() and 0x04 != 0
        val trainerSkip = if (hasTrainer) TRAINER_SIZE else 0
        val prgStart = INES_HEADER_SIZE + trainerSkip
        val prgSize = prgBanks * PRG_BANK_BYTES
        val chrStart = prgStart + prgSize
        val chrSize = chrBanks * CHR_BANK_BYTES

        val md5 = MessageDigest.getInstance("MD5")
        if (prgSize > 0) md5.update(romImage, prgStart, prgSize)
        if (chrSize > 0) md5.update(romImage, chrStart, chrSize)
        return "base64:" + Base64.getEncoder().encodeToString(md5.digest())
    }

    fun write(movie: Movie): String {
        val sb = StringBuilder()
        sb.appendLine("version ${Movie.FM2_VERSION}")
        sb.appendLine("emuVersion ${movie.emuVersion}")
        sb.appendLine("rerecordCount ${movie.rerecordCount}")
        if (movie.palFlag) sb.appendLine("palFlag 1")
        sb.appendLine("romFilename ${movie.romFilename}")
        sb.appendLine("romChecksum ${movie.romChecksum}")
        sb.appendLine("guid ${movie.guid}")
        sb.appendLine("fourscore ${movie.fourscore.toFm2()}")
        sb.appendLine("port0 ${movie.port0}")
        sb.appendLine("port1 ${movie.port1}")
        sb.appendLine("port2 ${movie.port2}")
        movie.savestateBase64?.takeIf { it.isNotEmpty() }?.let { sb.appendLine("savestate $it") }
        movie.inputs.forEach { sb.appendLine(encodeLine(it, movie)) }
        return sb.toString()
    }

    fun read(text: String): Movie {
        var emuVersion = Movie.NESTLIN_EMU_VERSION
        var rerecordCount = 0
        var palFlag = false
        var romFilename = ""
        var romChecksum = ""
        var guid = Movie.ZERO_GUID
        var fourscore = false
        var port0 = Movie.PORT_GAMEPAD
        var port1 = Movie.PORT_GAMEPAD
        var port2 = Movie.PORT_NONE
        var savestateBase64: String? = null
        val inputs = mutableListOf<MovieInput>()

        text.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r', '\n')
            when {
                line.isEmpty() -> Unit
                line.startsWith("|") -> inputs.add(decodeLine(line, fourscore, port0, port1))
                else -> {
                    val key = line.substringBefore(' ')
                    val value = line.substringAfter(' ', "")
                    when (key) {
                        "emuVersion" -> emuVersion = value.toIntOrNull() ?: emuVersion
                        "rerecordCount" -> rerecordCount = value.toIntOrNull() ?: 0
                        "palFlag" -> palFlag = value.trim() == "1"
                        "romFilename" -> romFilename = value
                        "romChecksum" -> romChecksum = value
                        "guid" -> guid = value
                        "fourscore" -> fourscore = value.trim() == "1"
                        "port0" -> port0 = value.toIntOrNull() ?: port0
                        "port1" -> port1 = value.toIntOrNull() ?: port1
                        "port2" -> port2 = value.toIntOrNull() ?: port2
                        "savestate" -> savestateBase64 = value.takeIf { it.isNotEmpty() }
                    }
                }
            }
        }
        return Movie(
            romFilename, romChecksum, palFlag, rerecordCount, guid,
            fourscore, port0, port1, port2, emuVersion, inputs, savestateBase64,
        )
    }

    private fun encodeLine(input: MovieInput, movie: Movie): String =
        if (movie.fourscore) {
            "|${input.commands}|${encodePad(input.controller1)}|${encodePad(input.controller2)}|" +
                "${encodePad(input.controller3)}|${encodePad(input.controller4)}||"
        } else {
            "|${input.commands}|${encodePort(input.controller1, input.zapper1, movie.port0)}|" +
                "${encodePort(input.controller2, input.zapper2, movie.port1)}||"
        }

    private fun encodePort(bitmap: Int, zapper: MovieZapperInput?, portType: Int): String = when (portType) {
        Movie.PORT_NONE -> ""
        Movie.PORT_GAMEPAD -> encodePad(bitmap)
        Movie.PORT_ZAPPER -> encodeZapper(zapper ?: MovieZapperInput())
        else -> throw IllegalArgumentException("Unsupported FM2 port device code $portType")
    }

    private fun encodePad(bitmap: Int): String =
        FM2_LAYOUT.joinToString("") { (ch, btn) -> if (bitmap and btn.mask != 0) ch.toString() else "." }

    private fun encodeZapper(zapper: MovieZapperInput): String {
        val x = zapper.x.toString().padStart(3, '0')
        val y = zapper.y.toString().padStart(3, '0')
        return "$x $y ${zapper.button} ${zapper.bogo} ${java.lang.Long.toUnsignedString(zapper.zapHit)}"
    }

    private fun decodeLine(line: String, fourscore: Boolean, port0: Int, port1: Int): MovieInput {
        val fields = line.split('|')
        val commands = fields.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        if (fourscore) {
            return MovieInput(
                controller1 = decodePad(fields.getOrNull(2) ?: ""),
                controller2 = decodePad(fields.getOrNull(3) ?: ""),
                commands = commands,
                controller3 = decodePad(fields.getOrNull(4) ?: ""),
                controller4 = decodePad(fields.getOrNull(5) ?: ""),
            )
        }

        var controller1 = 0
        var controller2 = 0
        var zapper1: MovieZapperInput? = null
        var zapper2: MovieZapperInput? = null
        when (port0) {
            Movie.PORT_GAMEPAD -> controller1 = decodePad(fields.getOrNull(2) ?: "")
            Movie.PORT_ZAPPER -> zapper1 = decodeZapper(fields.getOrNull(2) ?: "")
            Movie.PORT_NONE -> Unit
        }
        when (port1) {
            Movie.PORT_GAMEPAD -> controller2 = decodePad(fields.getOrNull(3) ?: "")
            Movie.PORT_ZAPPER -> zapper2 = decodeZapper(fields.getOrNull(3) ?: "")
            Movie.PORT_NONE -> Unit
        }
        return MovieInput(
            controller1 = controller1,
            controller2 = controller2,
            commands = commands,
            zapper1 = zapper1,
            zapper2 = zapper2,
        )
    }

    private fun decodeZapper(field: String): MovieZapperInput {
        val parts = field.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return MovieZapperInput(
            x = parts.getOrNull(0)?.toIntOrNull() ?: 0,
            y = parts.getOrNull(1)?.toIntOrNull() ?: 0,
            button = parts.getOrNull(2)?.toIntOrNull() ?: 0,
            bogo = parts.getOrNull(3)?.toIntOrNull() ?: 0,
            zapHit = parseUnsignedDecimal(parts.getOrNull(4)),
        )
    }

    private fun parseUnsignedDecimal(value: String?): Long = try {
        java.lang.Long.parseUnsignedLong(value ?: "0")
    } catch (_: NumberFormatException) {
        0
    }

    private fun decodePad(pad: String): Int {
        var bitmap = 0
        FM2_LAYOUT.forEachIndexed { i, (_, btn) ->
            val ch = pad.getOrNull(i) ?: '.'
            if (ch != '.' && ch != ' ') bitmap = bitmap or btn.mask
        }
        return bitmap
    }

    private fun Boolean.toFm2(): String = if (this) "1" else "0"
}
