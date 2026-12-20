package com.github.alondero.nestlin

import com.github.alondero.nestlin.gamepak.GamePak
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInput
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

object SaveState {
    private const val MAGIC = 0x4E53544C
    const val VERSION = 15

    private const val MIN_SUPPORTED_VERSION = 4

    const val MAX_RA_PROGRESS_BYTES: Int = 1 * 1024 * 1024
    const val MAX_MAPPER_STATE_BYTES: Int = 1 * 1024 * 1024

    fun interface ProgressCapture {
        fun capture(): ByteArray?
    }

    fun interface ProgressRestore {
        fun restore(progress: ByteArray?)
    }

    class SerializationScratch {
        internal val mapperBuffer = ByteArrayOutputStream()
    }

    class IncompatibleSaveStateException(message: String) : RuntimeException(message)

    private val EMPTY_PROGRESS = ByteArray(0)

    fun save(
        nestlin: Nestlin,
        out: OutputStream,
        captureProgress: ProgressCapture = ProgressCapture { null },
        version: Int = VERSION,
        serializationScratch: SerializationScratch? = null,
    ) {
        val game = nestlin.cpu.currentGame
            ?: throw IllegalStateException("No game loaded; cannot save state")

        val dos = DataOutputStream(out)
        dos.writeInt(MAGIC)
        dos.writeInt(version)
        dos.writeLong(game.crc.value)
        dos.writeInt(game.header.mapper)

        nestlin.cpu.saveState(dos, version)
        nestlin.cpu.interruptController.saveState(dos)
        nestlin.memory.saveRamState(dos)
        nestlin.ppu.saveState(dos, version)
        nestlin.apu.saveState(dos, version)

        writeDeviceType(dos, nestlin.memory.portType(0))
        writeDeviceType(dos, nestlin.memory.portType(1))

        nestlin.memory.controller1.saveState(dos)
        nestlin.memory.controller2.saveState(dos)
        if (version >= 15) {
            nestlin.memory.controller3.saveState(dos)
            nestlin.memory.controller4.saveState(dos)
            nestlin.memory.fourScorePort1.saveState(dos)
            nestlin.memory.fourScorePort2.saveState(dos)
        }

        val mapperBuf = serializationScratch?.mapperBuffer?.apply { reset() } ?: ByteArrayOutputStream()
        nestlin.memory.mapper?.saveState(DataOutputStream(mapperBuf))
        dos.writeInt(mapperBuf.size())
        mapperBuf.writeTo(dos)

        val progress = captureProgress.capture()
        val progressToWrite = when {
            progress == null -> EMPTY_PROGRESS
            progress.size > MAX_RA_PROGRESS_BYTES -> EMPTY_PROGRESS
            else -> progress
        }
        dos.writeInt(progressToWrite.size)
        if (progressToWrite.isNotEmpty()) dos.write(progressToWrite)

        dos.flush()
    }

    fun load(
        nestlin: Nestlin,
        input: InputStream,
        restoreProgress: ProgressRestore = ProgressRestore {  },
    ) {
        val game = nestlin.cpu.currentGame
            ?: throw IllegalStateException("No game loaded; cannot load state")

        val dis = DataInputStream(input)
        val version = readValidatedHeader(dis, game)

        nestlin.cpu.loadState(dis, version)
        nestlin.cpu.interruptController.loadState(dis)
        nestlin.memory.loadRamState(dis)
        nestlin.ppu.loadState(dis, version)
        nestlin.apu.loadState(dis, version)

        if (version >= 5) {
            val port0Type = readDeviceType(dis)
            val port1Type = readDeviceType(dis)
            nestlin.memory.setPortType(0, port0Type)
            nestlin.memory.setPortType(1, port1Type)
        }

        nestlin.memory.controller1.loadState(dis)
        nestlin.memory.controller2.loadState(dis)
        if (version >= 15) {
            nestlin.memory.controller3.loadState(dis)
            nestlin.memory.controller4.loadState(dis)
            nestlin.memory.fourScorePort1.loadState(dis)
            nestlin.memory.fourScorePort2.loadState(dis)
        }

        val mapperLen = dis.readInt()
        if (mapperLen < 0 || mapperLen > MAX_MAPPER_STATE_BYTES) {
            throw IncompatibleSaveStateException(
                "Mapper state length $mapperLen is invalid (expected 0..$MAX_MAPPER_STATE_BYTES)"
            )
        }
        val mapperBytes = ByteArray(mapperLen)
        dis.readFully(mapperBytes)
        val mapper = nestlin.memory.mapper
            ?: throw IllegalStateException("No mapper present on Nestlin instance after ROM load")
        mapper.loadState(DataInputStream(ByteArrayInputStream(mapperBytes)))

        nestlin.memory.syncMirroringFromMapper()

        if (version >= 7) {
            val progressLen = dis.readInt()
            val progressBytes: ByteArray? = when {
                progressLen < 0 -> {
                    null
                }
                progressLen == 0 -> {
                    null
                }
                progressLen > MAX_RA_PROGRESS_BYTES -> {
                    runCatching { dis.skipBytes(progressLen) }
                    null
                }
                else -> {
                    val buf = ByteArray(progressLen)
                    dis.readFully(buf)
                    buf
                }
            }
            restoreProgress.restore(progressBytes)
        } else {
            restoreProgress.restore(null)
        }
    }

    internal fun validateHeader(nestlin: Nestlin, input: InputStream) {
        val game = nestlin.cpu.currentGame
            ?: throw IllegalStateException("No game loaded; cannot load state")
        try {
            readValidatedHeader(DataInputStream(input), game)
        } catch (_: EOFException) {
            throw IncompatibleSaveStateException("Truncated save state header")
        }
    }

    private fun readValidatedHeader(dis: DataInputStream, game: GamePak): Int {
        val magic = dis.readInt()
        if (magic != MAGIC) {
            throw IncompatibleSaveStateException("Not a Nestlin save state (bad magic: ${"%08X".format(magic)})")
        }
        val version = dis.readInt()
        if (version < MIN_SUPPORTED_VERSION || version > VERSION) {
            throw IncompatibleSaveStateException("Unsupported save state version $version (expected $MIN_SUPPORTED_VERSION..$VERSION)")
        }
        val romCrc = dis.readLong()
        if (romCrc != game.crc.value) {
            throw IncompatibleSaveStateException(
                "Save state ROM mismatch: state was made on CRC ${"%08X".format(romCrc)}, " +
                "but ${"%08X".format(game.crc.value)} is loaded"
            )
        }
        val mapperId = dis.readInt()
        if (mapperId != game.header.mapper) {
            throw IncompatibleSaveStateException(
                "Save state mapper mismatch: state mapper=$mapperId, current mapper=${game.header.mapper}"
            )
        }
        return version
    }

    private fun writeDeviceType(dos: DataOutputStream, type: com.github.alondero.nestlin.input.InputDevice.DeviceType) {
        val keyBytes = type.storageKey.toByteArray(Charsets.UTF_8)
        dos.writeByte(keyBytes.size)
        dos.write(keyBytes)
    }

    private fun readDeviceType(dis: DataInputStream): com.github.alondero.nestlin.input.InputDevice.DeviceType {
        val len = dis.readUnsignedByte()
        val bytes = ByteArray(len)
        dis.readFully(bytes)
        val key = String(bytes, Charsets.UTF_8)
        return com.github.alondero.nestlin.input.InputDevice.DeviceType.entries
            .firstOrNull { it.storageKey == key }
            ?: com.github.alondero.nestlin.input.InputDevice.DeviceType.STANDARD_GAMEPAD
    }
}

inline fun <reified T : Enum<T>> DataInput.readEnum(): T {
    val ordinal = readInt()
    return enumValues<T>().getOrNull(ordinal)
        ?: throw SaveState.IncompatibleSaveStateException(
            "Invalid ordinal $ordinal for enum ${T::class.simpleName}",
        )
}
