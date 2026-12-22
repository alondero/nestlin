package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.*
import com.github.alondero.nestlin.cpu.NmiSource
import java.io.DataInput
import java.io.DataOutput

class PpuAddressedMemory : NmiSource {
    val controller = Control()
    val mask = Mask()
    val status = Status()
    var oamAddress: Byte = 0
    var oamData: Byte = 0
    var scroll: Byte = 0
    var address: Byte = 0
    var data: Byte = 0

    var openBus: Byte = 0

    private var writeToggle = false

    val ppuInternalMemory = PpuInternalMemory()
    val objectAttributeMemory = ObjectAttributeMemory()

    val vRamAddress = VramAddress()
    val tempVRamAddress = VramAddress()
    var fineXScroll = 0

    var nmiOccurred = false
    var nmiOutput = false
    var vBlankDebug = false
    var vBlankReadCounter = 0
    var lastVBlankReadFrame = -1


    override fun nmiPending(): Boolean = nmiOccurred && controller.generateNmi()

    override fun acknowledgeNmi() {
        nmiOccurred = false
    }

    var debugLogStatusReads = false
    var currentFrameForDebug = 0
    data class StatusRead(val frame: Int, val value: Int, val bit7: Boolean)
    val statusReadLog = mutableListOf<StatusRead>()

    fun setVBlank() {
        status.register = status.register.setBit(7)
        nmiOccurred = true
    }

    fun clearVBlankAtPreRender() {
        status.clearFlags()
        nmiOccurred = false
    }

    fun enableDebugLogging() {
        debugLogStatusReads = true
        statusReadLog.clear()
    }

    fun disableDebugLogging() {
        debugLogStatusReads = false
    }

    fun setDebugFrame(frame: Int) {
        currentFrameForDebug = frame
    }

    fun writeOamData(value: Byte) {
        objectAttributeMemory[oamAddress.toUnsignedInt()] = value
        oamAddress = (oamAddress + 1).toSignedByte()
    }

    fun reset() {
        controller.reset()
        mask.reset()
        status.reset()
        oamAddress = 0
        oamData = 0
        scroll = 0
        address = 0
        data = 0
        openBus = 0

        writeToggle = false
    }

    fun saveState(out: DataOutput, version: Int = SaveState.VERSION) {
        out.writeByte(controller.register.toInt())
        out.writeByte(mask.register.toInt())
        out.writeByte(status.register.toInt())
        out.writeByte(oamAddress.toInt())
        out.writeByte(oamData.toInt())
        out.writeByte(scroll.toInt())
        out.writeByte(address.toInt())
        out.writeByte(data.toInt())
        if (version >= 11) out.writeByte(openBus.toInt())
        out.writeBoolean(writeToggle)
        vRamAddress.saveState(out)
        tempVRamAddress.saveState(out)
        out.writeInt(fineXScroll)
        out.writeBoolean(nmiOccurred)
        out.writeBoolean(nmiOutput)
        ppuInternalMemory.saveState(out)
        objectAttributeMemory.saveState(out)
    }

    fun loadState(input: DataInput, version: Int = SaveState.VERSION) {
        controller.register = input.readByte()
        mask.register = input.readByte()
        status.register = input.readByte()
        oamAddress = input.readByte()
        oamData = input.readByte()
        scroll = input.readByte()
        address = input.readByte()
        data = input.readByte()
        openBus = if (version >= 11) input.readByte() else 0
        writeToggle = input.readBoolean()
        vRamAddress.loadState(input)
        tempVRamAddress.loadState(input)
        fineXScroll = input.readInt()
        nmiOccurred = input.readBoolean()
        nmiOutput = input.readBoolean()
        ppuInternalMemory.loadState(input)
        objectAttributeMemory.loadState(input)
    }

    internal fun statusReadIsIdempotent(): Boolean {
        val value = ((status.register.toInt() and 0xE0) or (openBus.toInt() and 0x1F)).toSignedByte()
        return !writeToggle && !nmiOccurred && !status.vBlankStarted() && openBus == value
    }

    fun peek(register: Int): Byte = when (register and 7) {
        0 -> openBus
        1 -> openBus
        2 -> status.register
        3 -> openBus
        4 -> objectAttributeMemory[oamAddress.toUnsignedInt()]
        5 -> openBus
        6 -> openBus
        else  -> data
    }

    operator fun get(addr: Int): Byte {
        return when (addr) {
            0 -> openBus
            1 -> openBus
            2 -> {
                writeToggle = false
                val value = ((status.register.toInt() and 0xE0) or (openBus.toInt() and 0x1F)).toSignedByte()
                status.clearVBlank()
                nmiOccurred = false
                openBus = value
                if (debugLogStatusReads) {
                    val bit7 = (value.toUnsignedInt() and 0x80) != 0
                    statusReadLog.add(StatusRead(currentFrameForDebug, value.toUnsignedInt(), bit7))
                }
                value
            }
            3 -> openBus
            4 -> {
                val result = objectAttributeMemory[oamAddress.toUnsignedInt()]
                openBus = result
                result
            }
            5 -> openBus
            6 -> openBus
            else  -> {
                val vramAddr = vRamAddress.asAddress() and 0x3FFF
                val result: Byte
                if (vramAddr >= 0x3F00) {
                    val entry = ppuInternalMemory[vramAddr].toInt() and 0x3F
                    val paletteMask = if (mask.greyscale()) 0x30 else 0x3F
                    val combined = (entry and paletteMask) or (openBus.toInt() and 0xC0)
                    result = combined.toSignedByte()
                    openBus = result
                    data = ppuInternalMemory[vramAddr - 0x1000]
                } else {
                    result = data
                    data = ppuInternalMemory[vramAddr]
                }
                openBus = result
                vRamAddress.increment(controller.vramAddressIncrement())
                result
            }
        }
    }

    operator fun set(addr: Int, value: Byte) {
        openBus = value
        when (addr) {
            0 -> {
                val previousNmiEnabled = controller.generateNmi()
                controller.register = value
                tempVRamAddress.updateNameTable(value.toUnsignedInt() and 0x03)
                if (!previousNmiEnabled && controller.generateNmi() && status.vBlankStarted()) {
                    nmiOccurred = true
                }
            }
            1 -> {
                mask.register = value
            }
            2 -> status.register = value
            3 -> oamAddress = value
            4 -> writeOamData(value)
            5 -> {
                scroll = value
                if (writeToggle) {
                    tempVRamAddress.coarseYScroll = (value.toUnsignedInt() shr 3) and 0x1F
                    tempVRamAddress.fineYScroll = value.toUnsignedInt() and 0x07
                } else {
                    tempVRamAddress.coarseXScroll = (value.toUnsignedInt() shr 3) and 0x1F
                    fineXScroll = value.toUnsignedInt() and 0x07
                }
                writeToggle = !writeToggle
            }
            6 -> {
                address = value
                if (writeToggle) {
                    tempVRamAddress.setLowerByte(value)
                    vRamAddress.setFrom(tempVRamAddress)
                } else {
                    tempVRamAddress.setUpper7Bits(value)
                }
                writeToggle = !writeToggle
            }
            else  -> {
                val writeAddr = vRamAddress.asAddress() and 0x3FFF
                ppuInternalMemory[writeAddr] = value

                vRamAddress.increment(controller.vramAddressIncrement())
            }
        }
    }
}

class Control {
    var register: Byte = 0

    fun reset() {
        register = 0
    }

    fun baseNametableAddr() = 0x2000 + ((register.toUnsignedInt() and 0b00000011) * 0x400)
    fun vramAddressIncrement() = if (register.isBitSet(2)) 32 else 1
    fun spritePatternTableAddress() = if (register.isBitSet(3)) 0x1000 else 0
    fun backgroundPatternTableAddress() = if (register.isBitSet(4)) 0x1000 else 0
    fun spriteSize() = if (register.isBitSet(5)) SpriteSize.X_8_16 else SpriteSize.X_8_8
    fun generateNmi() = register.isBitSet(7)

    enum class SpriteSize {
        X_8_8, X_8_16
    }
}

class Mask {
    var register: Byte = 0

    fun reset() {
        register = 0
    }


    fun greyscale() = register.isBitSet(0)

    fun backgroundInLeftmost8px() = register.isBitSet(1)
    fun spritesInLeftmost8px() = register.isBitSet(2)
    fun showBackground() = register.isBitSet(3)
    fun showSprites() = register.isBitSet(4)
    fun emphasizeRed() = register.isBitSet(5)
    fun emphasizeGreen() = register.isBitSet(6)
    fun emphasizeBlue() = register.isBitSet(7)
}

class Status {
    var register: Byte = 0


    fun spriteOverflow() = register.isBitSet(5)
    fun sprite0Hit() = register.isBitSet(6)
    fun vBlankStarted() = register.isBitSet(7)

    fun reset() { register = 0 }

    fun clearOverflow() { register = register.clearBit(5) }
    fun clearVBlank() { register = register.clearBit(7) }

    fun clearFlags() {reset()}
}

