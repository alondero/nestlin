package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller as NesController

class GamepadInput(
    nesControllers: List<NesController>,
    initialConfig: GamepadConfig = GamepadConfig(),
) {
    private val hub = MultiGamepadInput(nesControllers, initialConfig)

    var captureListener: ((GamepadBinding) -> Unit)?
        get() = legacyCaptureListener
        set(value) {
            legacyCaptureListener = value
            if (value == null) {
                hub.captureListener = null
            } else {
                hub.captureListener = { _, binding -> value(binding) }
            }
        }
    private var legacyCaptureListener: ((GamepadBinding) -> Unit)? = null

    var captureListenerWithPlayer: ((Player, GamepadBinding) -> Unit)?
        get() = hub.captureListener
        set(value) { hub.captureListener = value }

    fun updateConfig(newConfig: GamepadConfig) {
        hub.updateConfig(newConfig)
    }

    fun initialize() {
        hub.initialize()
    }

    fun refreshControllers() {
        hub.refreshControllers()
    }

    fun poll() {
        hub.poll()
    }

    internal fun bindingFor(player: Player): GamepadPortBinding = hub.bindings.getValue(player)

    fun isControllerConnected(): Boolean = hub.isControllerConnected()

    fun getControllerName(): String? = hub.getControllerName()

    fun shutdown() {
        hub.shutdown()
    }
}
