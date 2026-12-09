package com.github.alondero.nestlin

import com.github.alondero.nestlin.input.InputSource
import com.github.alondero.nestlin.movie.PendingInputBuffer
import java.io.DataInput
import java.io.DataOutput

class Controller {

    private var liveButtons: Int = 0

    val inputSource: InputSource = InputSource.Live { liveButtons }

    var buttons: Int
        get() = liveButtons
        set(value) {
            updateButtons(value)
        }

    var pendingButtons: Int
        get() = pending.value
        set(value) {
            pending.value = value
        }

    private val pending = PendingInputBuffer()
    private val strobe = StrobeRegister()

    enum class Button(val mask: Int) {
        A(0x01),
        B(0x02),
        SELECT(0x04),
        START(0x08),
        UP(0x10),
        DOWN(0x20),
        LEFT(0x40),
        RIGHT(0x80)
    }

    fun write(value: Byte) {
        strobe.writeStrobe(value, inputSource.snapshot())
    }

    fun read(): Byte = strobe.read(inputSource.snapshot())

    fun peek(): Byte = strobe.peek(inputSource.snapshot())

    fun saveState(out: DataOutput) {
        out.writeInt(liveButtons)
        strobe.saveState(out)
    }

    fun loadState(input: DataInput) {
        liveButtons = input.readInt()
        strobe.loadState(input)
        pending.value = liveButtons
    }

    fun setButton(button: Button, pressed: Boolean) {
        val mask = button.mask
        updateButtons(if (pressed) liveButtons or mask else liveButtons and mask.inv())
    }

    fun setButtonBitmap(value: Int) {
        updateButtons(value)
    }

    fun commitPendingToButtons() {
        updateButtons(pending.value)
    }

    private fun updateButtons(newValue: Int) {
        liveButtons = newValue and 0xFF
        strobe.onButtonsChanged(liveButtons)
    }
}
