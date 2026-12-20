package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.PendingInput

class PendingInputBuffer : PendingInput {

    override var value: Int = 0
        set(newValue) {
            field = newValue and 0xFF
        }

    fun press(mask: Int) {
        value = value or mask
    }

    fun release(mask: Int) {
        value = value and mask.inv()
    }

    fun update(mask: Int, pressed: Boolean) {
        value = if (pressed) value or mask else value and mask.inv()
    }

    fun clear() {
        value = 0
    }
}
