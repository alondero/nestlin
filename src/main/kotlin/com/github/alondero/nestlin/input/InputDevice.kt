package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller
import com.github.alondero.nestlin.StrobeRegister
import java.io.DataInput
import java.io.DataOutput

sealed interface InputDevice {

    val readObservesPpu: Boolean get() = false

    fun read(): Byte

    fun peek(): Byte

    fun writeStrobe(bit: Boolean)

    fun saveState(out: DataOutput)

    fun loadState(input: DataInput)

    enum class DeviceType(val storageKey: String) {
        NONE("none"),
        STANDARD_GAMEPAD("standard"),
        ZAPPER("zapper"),
        FOURSCORE("fourscore"),
    }
}

class StandardGamepad(val controller: Controller) : InputDevice {

    override fun read(): Byte = controller.read()

    override fun peek(): Byte = controller.peek()

    override fun writeStrobe(bit: Boolean) {
        controller.write(if (bit) 1.toByte() else 0.toByte())
    }

    override fun saveState(out: DataOutput) = controller.saveState(out)

    override fun loadState(input: DataInput) = controller.loadState(input)
}

abstract class OpenBusOnlyDevice : InputDevice {
    override fun read(): Byte = StrobeRegister.OPEN_BUS_MASK.toByte()
    override fun peek(): Byte = StrobeRegister.OPEN_BUS_MASK.toByte()
    override fun writeStrobe(bit: Boolean) {
    }
    override fun saveState(out: DataOutput) {
    }
    override fun loadState(input: DataInput) {
    }
}

class Zapper(
    private val triggerProvider: () -> Boolean = { false },
    private val lightSensor: () -> Boolean = { false },
    private val lightSnapshot: () -> Boolean = { false },
    private val isPort2: Boolean = true,
) : OpenBusOnlyDevice() {

    override val readObservesPpu: Boolean get() = isPort2

    override fun read(): Byte = if (isPort2) {
        val trigger = if (triggerProvider()) 0x10 else 0x00
        val light = if (lightSensor()) 0x00 else 0x08
        (StrobeRegister.OPEN_BUS_MASK or trigger or light).toByte()
    } else {
        0
    }

    override fun peek(): Byte = if (isPort2) {
        val trigger = if (triggerProvider()) 0x10 else 0x00
        val light = if (lightSnapshot()) 0x00 else 0x08
        (StrobeRegister.OPEN_BUS_MASK or trigger or light).toByte()
    } else {
        0
    }
}

class NoDevice : OpenBusOnlyDevice()
