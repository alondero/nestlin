package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller as NesController
import net.java.games.input.Controller
import net.java.games.input.ControllerEnvironment

internal class MultiGamepadInput(
    nesControllers: List<NesController>,
    private var config: GamepadConfig,
) {
    val bindings: Map<Player, GamepadPortBinding> = nesControllers
        .zip(Player.entries)
        .associate { (ctrl, player) -> player to GamepadPortBinding(player, ctrl, config) }

    private val bindingList = bindings.values.toList()

    var captureListener: ((Player, GamepadBinding) -> Unit)? = null
        set(value) {
            field = value
            bindings.forEach { (player, binding) ->
                binding.captureListener = value?.let { listener ->
                    { binding -> listener(player, binding) }
                }
            }
        }

    private var initialized = false

    fun initialize() {
        try {
            JInputNatives.prepare()
            initialized = true
            println("[GAMEPAD] Multi-gamepad hub initialized")
            refreshControllers()
        } catch (e: Exception) {
            println("[GAMEPAD] Failed to initialize: ${e.message}")
            initialized = false
        }
    }

    fun refreshControllers() {
        if (!initialized) return
        try {
            val controllers = ControllerEnvironment.getDefaultEnvironment().controllers
            val gamepads = controllers.filter {
                it.type == Controller.Type.GAMEPAD || it.type == Controller.Type.STICK
            }
            assignGamepads(gamepads)
        } catch (e: Exception) {
            println("[GAMEPAD] Error refreshing controllers: ${e.message}")
        }
    }

    internal fun assignGamepads(gamepads: List<Controller>) {
        assignGamepadsByName(gamepads.map { it.name }) { name ->
            gamepads.firstOrNull { it.name == name }
        }
    }

    internal fun assignGamepadsByName(
        names: List<String>,
        resolveController: (String) -> Controller?,
    ) {
        val attachedNames = bindings.values.mapNotNull { it.jinputController?.name }.toSet()
        val unassigned = names.filter { it !in attachedNames }

        val slots = Player.entries.map { it to bindings.getValue(it) }
        var nextPad = 0
        for ((_, binding) in slots) {
            if (binding.jinputController != null) continue
            if (nextPad >= unassigned.size) break
            val name = unassigned[nextPad]
            resolveController(name)?.let { binding.attachController(it) }
            nextPad++
            println("[GAMEPAD] Controller connected ($name, player=${binding.player})")
        }
    }

    fun poll() {
        if (!initialized) return
        var index = 0
        while (index < bindingList.size) {
            if (!bindingList[index].poll()) {
                refreshControllers()
            }
            index++
        }
    }

    fun updateConfig(newConfig: GamepadConfig) {
        config = newConfig
        bindings.values.forEach { it.updateConfig(newConfig) }
    }

    fun shutdown() {
        if (initialized) {
            bindings.values.forEach { it.detachController() }
            initialized = false
            println("[GAMEPAD] Shutdown complete")
        }
    }

    fun isControllerConnected(): Boolean =
        bindings.values.any { it.jinputController != null }

    fun getControllerName(): String? =
        bindings.values.firstNotNullOfOrNull { it.jinputController?.name }
}
