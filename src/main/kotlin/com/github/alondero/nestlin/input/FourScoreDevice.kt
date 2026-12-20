package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller
import com.github.alondero.nestlin.StrobeRegister
import java.io.DataInput
import java.io.DataOutput

class FourScoreDevice(
    private val primary: Controller,
    private val secondary: Controller,
    private val signatureBit: Int,
) : InputDevice {
    private var shiftRegister: Int = 0
    private var strobe: Boolean = false

    override fun read(): Byte {
        val data = if (strobe) {
            report() and 1
        } else {
            val bit = shiftRegister and 1
            shiftRegister = (shiftRegister shr 1) or FILL_BIT
            bit
        }
        return (StrobeRegister.OPEN_BUS_MASK or data).toByte()
    }

    override fun peek(): Byte {
        val data = if (strobe) report() and 1 else shiftRegister and 1
        return (StrobeRegister.OPEN_BUS_MASK or data).toByte()
    }

    override fun writeStrobe(bit: Boolean) {
        if (bit || strobe) shiftRegister = report()
        strobe = bit
    }

    override fun saveState(out: DataOutput) {
        out.writeInt(shiftRegister)
        out.writeBoolean(strobe)
    }

    override fun loadState(input: DataInput) {
        shiftRegister = input.readInt()
        strobe = input.readBoolean()
    }

    private fun report(): Int =
        (primary.inputSource.snapshot() and 0xFF) or
            ((secondary.inputSource.snapshot() and 0xFF) shl 8) or
            (1 shl signatureBit)

    private companion object {
        const val FILL_BIT = 1 shl 23
    }
}
