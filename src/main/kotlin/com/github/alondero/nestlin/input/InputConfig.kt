package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import javafx.scene.input.KeyCode
import java.io.File

data class InputConfig(
    val keyboard: PlayerKeyBindings = PlayerKeyBindings(),

    val gamepad: GamepadConfig = GamepadConfig(),

    val ports: PortAssignment = PortAssignment(),
) {
    companion object {
        private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

        private const val FILE_NAME = "input.json"

        val SUPPORTED_DEVICE_TYPES: List<com.github.alondero.nestlin.input.InputDevice.DeviceType> =
            listOf(
                com.github.alondero.nestlin.input.InputDevice.DeviceType.STANDARD_GAMEPAD,
                com.github.alondero.nestlin.input.InputDevice.DeviceType.ZAPPER,
                com.github.alondero.nestlin.input.InputDevice.DeviceType.NONE,
            )
        private val defaultConfigDir = File(System.getProperty("user.home"), ".config/nestlin")

        fun firstPlayerForKey(code: KeyCode, bindings: PlayerKeyBindings): Player? {
            if (bindings.player1.containsKey(code.name)) return Player.ONE
            if (bindings.player2.containsKey(code.name)) return Player.TWO
            return null
        }

        fun load(configDir: File = defaultConfigDir): InputConfig {
            val configFile = File(configDir, FILE_NAME)
            return try {
                if (configFile.exists()) {
                    println("[INPUT] Loading config from ${configFile.absolutePath}")
                    val raw = gson.fromJson(configFile.readText(), InputConfig::class.java)
                    raw?.migrateFromLegacy() ?: InputConfig()
                } else {
                    println("[INPUT] No config file found, using defaults")
                    InputConfig()
                }
            } catch (e: Exception) {
                println("[INPUT] Error loading config: ${e.message}, using defaults")
                InputConfig()
            }
        }

        fun save(config: InputConfig, configDir: File = defaultConfigDir) {
            val configFile = File(configDir, FILE_NAME)
            try {
                configDir.mkdirs()
                configFile.writeText(gson.toJson(config))
                println("[INPUT] Saved config to ${configFile.absolutePath}")
            } catch (e: Exception) {
                println("[INPUT] Error saving config: ${e.message}")
            }
        }

        fun createDefaultIfMissing(configDir: File = defaultConfigDir) {
            if (!File(configDir, FILE_NAME).exists()) {
                save(InputConfig(), configDir)
            }
        }
    }

    fun getButtonForKey(keyCode: KeyCode, player: Player): Controller.Button? {
        val bindings = when (player) {
            Player.ONE -> keyboard.player1
            Player.TWO -> keyboard.player2
        }
        val buttonName = bindings[keyCode.name] ?: return null
        return try {
            Controller.Button.valueOf(buttonName)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun migrateFromLegacy(): InputConfig = this
}

data class PortAssignment(
    val port1: com.github.alondero.nestlin.input.InputDevice.DeviceType =
        com.github.alondero.nestlin.input.InputDevice.DeviceType.STANDARD_GAMEPAD,
    val port2: com.github.alondero.nestlin.input.InputDevice.DeviceType =
        com.github.alondero.nestlin.input.InputDevice.DeviceType.STANDARD_GAMEPAD,
)

enum class Player { ONE, TWO }

data class PlayerKeyBindings(
    val player1: Map<String, String> = defaultPlayer1Keyboard,
    val player2: Map<String, String> = defaultPlayer2Keyboard,
) {
    companion object {
        val defaultPlayer1Keyboard: Map<String, String> = mapOf(
            "Z" to "A",
            "X" to "B",
            "SPACE" to "SELECT",
            "ENTER" to "START",
            "UP" to "UP",
            "DOWN" to "DOWN",
            "LEFT" to "LEFT",
            "RIGHT" to "RIGHT",
        )

        val defaultPlayer2Keyboard: Map<String, String> = mapOf(
            "NUMPAD0" to "A",
            "DECIMAL" to "B",
            "ADD" to "SELECT",
            "NUMPAD_ENTER" to "START",
            "NUMPAD8" to "UP",
            "NUMPAD2" to "DOWN",
            "NUMPAD4" to "LEFT",
            "NUMPAD6" to "RIGHT",
        )

        @Deprecated("Use defaultPlayer1Keyboard instead", ReplaceWith("defaultPlayer1Keyboard"))
        val defaultKeyboardMapping: Map<String, String> get() = defaultPlayer1Keyboard
    }
}

data class GamepadConfig(
    val bindings: Map<String, String> = defaultBindings,

    val axisDeadzone: Float = 0.5f,

    val playerAssignment: Map<Int, Player> = emptyMap(),
) {
    companion object {
        val defaultBindings = mapOf(
            "btn:0" to "A",
            "btn:1" to "B",
            "btn:6" to "SELECT",
            "btn:7" to "START",
            "btn:11" to "UP",
            "btn:12" to "DOWN",
            "btn:13" to "LEFT",
            "btn:14" to "RIGHT",
        )
    }

    fun getButtonForBinding(binding: GamepadBinding): Controller.Button? {
        val name = bindings[binding.storageKey] ?: return null
        return try {
            Controller.Button.valueOf(name)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
