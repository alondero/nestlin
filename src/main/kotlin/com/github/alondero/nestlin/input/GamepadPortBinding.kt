package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.Controller as NesController
import net.java.games.input.Component
import net.java.games.input.Controller

internal class GamepadPortBinding(
    val player: Player,
    val nesController: NesController,
    private var config: GamepadConfig,
) {
    var jinputController: Controller? = null
        private set

    var captureListener: ((GamepadBinding) -> Unit)? = null

    private val previousButtonStates = mutableMapOf<String, Boolean>()
    private val previousAxisStates = mutableMapOf<String, AxisDirection?>()
    private val previousPovStates = mutableMapOf<String, PovDirection>()

    fun attachController(controller: Controller) {
        jinputController = controller
        previousButtonStates.clear()
        previousAxisStates.clear()
        previousPovStates.clear()
    }

    fun detachController() {
        jinputController = null
        previousButtonStates.clear()
        previousAxisStates.clear()
        previousPovStates.clear()
        NesController.Button.entries.forEach { nesController.setButton(it, false) }
    }

    fun updateConfig(newConfig: GamepadConfig) {
        config = newConfig
    }

    fun poll(): Boolean {
        val gamepad = jinputController ?: return true
        try {
            if (!gamepad.poll()) {
                println("[GAMEPAD] Controller disconnected (${gamepad.name}, player=$player)")
                detachController()
                return false
            }
            for (component in gamepad.components) {
                val value = component.pollData
                val id = component.identifier.name
                when {
                    containsIgnoreCase(id, "pov") || containsIgnoreCase(id, "hat") -> processPov(component, value)
                    component.isAnalog -> processAxis(component, value)
                    else -> processButton(component, value)
                }
            }
        } catch (e: Exception) {
        }
        return true
    }

    private fun processButton(component: Component, value: Float) {
        val pressed = value > 0.5f
        val componentId = component.identifier.name
        val wasPressed = previousButtonStates[componentId] ?: false

        if (pressed != wasPressed) {
            previousButtonStates[componentId] = pressed

            val listener = captureListener
            if (listener != null) {
                if (pressed) componentToIndex(componentId)?.let { listener(GamepadBinding.ButtonIndex(it)) }
                return
            }

            val nesButton = mapButtonToNes(componentId)
            if (nesButton != null) {
                nesController.setButton(nesButton, pressed)
            }
        }
    }

    private fun processAxis(component: Component, value: Float) {
        val componentId = component.identifier.name
        val deadzone = config.axisDeadzone

        val isX = componentId.contains('x') || componentId.contains('X')
        val isY = componentId.contains('y') || componentId.contains('Y')
        if (!isX && !isY) return

        val previous = previousAxisStates[componentId]
        val current = GamepadEventClassifier.axisDirection(value, deadzone)

        if (captureListener != null) {
            val transition = GamepadEventClassifier.axisTransition(
                componentId, value, deadzone,
                wasPos = previous == AxisDirection.POSITIVE,
                wasNeg = previous == AxisDirection.NEGATIVE,
            )
            transition?.let { captureListener?.invoke(it) }
            previousAxisStates[componentId] = current
            return
        }

        previousAxisStates[componentId] = current
        if (current == previous) return

        if (current != null) {
            config.getButtonForBinding(GamepadBinding.Axis(componentId, current))?.let { bound ->
                previous?.let { prevDir ->
                    config.getButtonForBinding(GamepadBinding.Axis(componentId, prevDir))
                        ?.let { nesController.setButton(it, false) }
                }
                nesController.setButton(bound, true)
                return
            }
        } else {
            previous?.let { prevDir ->
                config.getButtonForBinding(GamepadBinding.Axis(componentId, prevDir))
                    ?.let { nesController.setButton(it, false) }
            }
        }

        if (isX) {
            updateAxisButton("${componentId}_left", current == AxisDirection.NEGATIVE, NesController.Button.LEFT)
            updateAxisButton("${componentId}_right", current == AxisDirection.POSITIVE, NesController.Button.RIGHT)
        }
        if (isY) {
            updateAxisButton("${componentId}_up", current == AxisDirection.NEGATIVE, NesController.Button.UP)
            updateAxisButton("${componentId}_down", current == AxisDirection.POSITIVE, NesController.Button.DOWN)
        }
    }

    private fun processPov(component: Component, value: Float) {
        val componentId = component.identifier.name
        processPovByValue(componentId, value)
    }

    private fun processPovByValue(componentId: String, value: Float) {
        val current = GamepadEventClassifier.povDirection(value)
        val previous = previousPovStates[componentId]

        if (captureListener != null) {
            GamepadEventClassifier.povTransition(componentId, value, previous)
                ?.let { captureListener?.invoke(it) }
            previousPovStates[componentId] = current
            return
        }

        if (current == previous) return
        previousPovStates[componentId] = current

        val northTarget = nesFor(componentId, PovDirection.N, NesController.Button.UP)
        val southTarget = nesFor(componentId, PovDirection.S, NesController.Button.DOWN)
        val westTarget = nesFor(componentId, PovDirection.W, NesController.Button.LEFT)
        val eastTarget = nesFor(componentId, PovDirection.E, NesController.Button.RIGHT)

        if (northTarget != southTarget && northTarget != westTarget && northTarget != eastTarget) {
            updatePovButton(componentId, northTarget, isCardinalOrDiagonalOf(current, NesController.Button.UP))
        }
        if (southTarget != westTarget && southTarget != eastTarget) {
            updatePovButton(componentId, southTarget, isCardinalOrDiagonalOf(current, NesController.Button.DOWN))
        }
        if (westTarget != eastTarget) {
            updatePovButton(componentId, westTarget, isCardinalOrDiagonalOf(current, NesController.Button.LEFT))
        }
        updatePovButton(componentId, eastTarget, isCardinalOrDiagonalOf(current, NesController.Button.RIGHT))
    }

    private fun updatePovButton(componentId: String, nesButton: NesController.Button, pressed: Boolean) {
        updateAxisButton("${componentId}_${nesButton.name}", pressed, nesButton)
    }

    private fun nesFor(componentId: String, dir: PovDirection, defaultNes: NesController.Button): NesController.Button =
        config.getButtonForBinding(GamepadBinding.Pov(componentId, dir)) ?: defaultNes

    internal fun isCardinalOrDiagonalOf(current: PovDirection, nesButton: NesController.Button): Boolean = when (nesButton) {
        NesController.Button.UP -> current == PovDirection.N || current == PovDirection.NW || current == PovDirection.NE
        NesController.Button.DOWN -> current == PovDirection.S || current == PovDirection.SW || current == PovDirection.SE
        NesController.Button.LEFT -> current == PovDirection.W || current == PovDirection.NW || current == PovDirection.SW
        NesController.Button.RIGHT -> current == PovDirection.E || current == PovDirection.NE || current == PovDirection.SE
        else -> false
    }

    internal fun mapButtonToNes(buttonId: String): NesController.Button? {
        componentToIndex(buttonId)?.let { index ->
            config.getButtonForBinding(GamepadBinding.ButtonIndex(index))?.let { return it }
        }
        return when (buttonId.lowercase()) {
            "0", "button 0", "a" -> NesController.Button.A
            "1", "button 1", "b" -> NesController.Button.B
            "6", "button 6", "back", "select" -> NesController.Button.SELECT
            "7", "button 7", "start" -> NesController.Button.START
            "2", "button 2", "x" -> null
            "3", "button 3", "y" -> null
            "up", "dpad up" -> NesController.Button.UP
            "down", "dpad down" -> NesController.Button.DOWN
            "left", "dpad left" -> NesController.Button.LEFT
            "right", "dpad right" -> NesController.Button.RIGHT
            else -> null
        }
    }

    internal fun componentToIndex(componentId: String): Int? =
        componentId.filter { it.isDigit() }.toIntOrNull()

    private fun updateAxisButton(axisName: String, pressed: Boolean, nesButton: NesController.Button) {
        val key = "${axisName}_${nesButton.name}"
        val wasPressed = previousButtonStates[key] ?: false
        if (pressed != wasPressed) {
            previousButtonStates[key] = pressed
            nesController.setButton(nesButton, pressed)
        }
    }

    private fun containsIgnoreCase(value: String, token: String): Boolean {
        for (offset in 0..value.length - token.length) {
            if (value.regionMatches(offset, token, 0, token.length, ignoreCase = true)) return true
        }
        return false
    }
}
