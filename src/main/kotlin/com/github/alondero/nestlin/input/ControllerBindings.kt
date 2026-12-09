package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller.Button

class ControllerBindings private constructor(
    keyboard: Map<Button, String>,
    gamepad: Map<Button, GamepadBinding>,
) {
    private val keyboard = keyboard.toMutableMap()
    private val gamepad = gamepad.toMutableMap()

    var listeningFor: Button? = null
        private set

    fun keyFor(button: Button): String? = keyboard[button]

    fun padFor(button: Button): GamepadBinding? = gamepad[button]

    val gamepadBindings: Map<Button, GamepadBinding> get() = gamepad

    fun startListening(button: Button) {
        listeningFor = button
    }

    fun cancel() {
        listeningFor = null
    }

    fun captureKey(keyName: String): Button? {
        val target = listeningFor ?: return null
        keyboard.entries.filter { it.value == keyName && it.key != target }
            .map { it.key }
            .forEach { keyboard.remove(it) }
        keyboard[target] = keyName
        listeningFor = null
        return target
    }

    fun capture(binding: GamepadBinding): Button? {
        val target = listeningFor ?: return null
        gamepad.entries.filter { it.value == binding && it.key != target }
            .map { it.key }
            .forEach { gamepad.remove(it) }
        gamepad[target] = binding
        listeningFor = null
        return target
    }

    fun resetToDefaults() {
        keyboard.clear()
        keyboard.putAll(defaultKeyboard())
        gamepad.clear()
        gamepad.putAll(defaultGamepad())
        listeningFor = null
    }

    fun toInputConfig(base: InputConfig, player: Player = Player.ONE): InputConfig {
        val keyboardMap = keyboard.entries.associate { (button, key) -> key to button.name }
        val bindings = gamepad.entries.associate { (button, binding) -> binding.storageKey to button.name }
        val finalBindings = if (bindings.isEmpty()) base.gamepad.bindings else bindings
        val newKeyboard = when (player) {
            Player.ONE -> PlayerKeyBindings(player1 = keyboardMap, player2 = base.keyboard.player2)
            Player.TWO -> PlayerKeyBindings(player1 = base.keyboard.player1, player2 = keyboardMap)
        }
        return base.copy(
            keyboard = newKeyboard,
            gamepad = base.gamepad.copy(bindings = finalBindings),
        )
    }

    companion object {
        private fun defaultKeyboard(): Map<Button, String> =
            PlayerKeyBindings.defaultPlayer1Keyboard.entries
                .mapNotNull { (key, name) -> nesButton(name)?.let { it to key } }
                .toMap()

        private fun defaultGamepad(): Map<Button, GamepadBinding> =
            GamepadConfig.defaultBindings.entries
                .mapNotNull { (key, name) ->
                    val binding = GamepadBinding.fromStorageKey(key) ?: return@mapNotNull null
                    nesButton(name)?.let { it to binding }
                }
                .toMap()

        private fun nesButton(name: String): Button? =
            try {
                Button.valueOf(name)
            } catch (e: IllegalArgumentException) {
                null
            }

        fun defaults(): ControllerBindings = ControllerBindings(defaultKeyboard(), defaultGamepad())

        fun fromInputConfig(cfg: InputConfig, player: Player = Player.ONE): ControllerBindings {
            val keyboardMap = when (player) {
                Player.ONE -> cfg.keyboard.player1
                Player.TWO -> cfg.keyboard.player2
            }
            val keyboard = keyboardMap.entries
                .mapNotNull { (key, name) -> nesButton(name)?.let { it to key } }
                .toMap()
            val gamepad = cfg.gamepad.bindings.entries
                .mapNotNull { (key, name) ->
                    val binding = GamepadBinding.fromStorageKey(key) ?: return@mapNotNull null
                    val button = nesButton(name) ?: return@mapNotNull null
                    button to binding
                }
                .toMap()
            return ControllerBindings(keyboard, gamepad)
        }
    }
}
