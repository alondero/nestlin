package com.github.alondero.nestlin

import java.io.DataInput
import java.io.DataOutput

class StrobeRegister {
    private var shiftRegister: Int = 0
    private var strobe: Boolean = false

    fun writeStrobe(value: Byte, currentButtons: Int) {
        val newStrobe = (value.toUnsignedInt() and 1) == 1
        if (newStrobe) shiftRegister = currentButtons and 0xFF
        strobe = newStrobe
    }

    fun read(currentButtons: Int): Byte {
        val data = if (strobe) {
            currentButtons and Controller.Button.A.mask
        } else {
            val bit = shiftRegister and 1
            shiftRegister = (shiftRegister shr 1) or 0x80
            bit
        }
        return (OPEN_BUS_MASK or data).toByte()
    }

    fun peek(currentButtons: Int): Byte {
        val data = if (strobe) {
            currentButtons and Controller.Button.A.mask
        } else {
            shiftRegister and 1
        }
        return (OPEN_BUS_MASK or data).toByte()
    }

    fun onButtonsChanged(currentButtons: Int) {
        if (strobe) shiftRegister = currentButtons
    }

    fun saveState(out: DataOutput) {
        out.writeInt(shiftRegister)
        out.writeBoolean(strobe)
    }

    fun loadState(input: DataInput) {
        shiftRegister = input.readInt()
        strobe = input.readBoolean()
    }

    internal companion object {
        const val OPEN_BUS_MASK = 0x40
    }
}
