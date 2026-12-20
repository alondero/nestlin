package com.github.alondero.nestlin.input

import net.java.games.input.Component
import net.java.games.input.Controller
import net.java.games.input.EventQueue
import net.java.games.input.Rumbler

internal class FakeJInputIdentifier(name: String) : Component.Identifier(name)

internal class FakeJInputComponent(
    name: String,
    var pollValue: Float,
    private val analog: Boolean = false,
) : Component {
    private val identifier = FakeJInputIdentifier(name)

    override fun getIdentifier(): Component.Identifier = identifier
    override fun isRelative(): Boolean = false
    override fun isAnalog(): Boolean = analog
    override fun getDeadZone(): Float = 0.0f
    override fun getPollData(): Float = pollValue
    override fun getName(): String = identifier.name
}

internal class FakeJInputController(
    private val controllerName: String,
    private val controllerComponents: Array<Component>,
) : Controller {
    override fun getControllers(): Array<Controller> = emptyArray()
    override fun getType(): Controller.Type = Controller.Type.GAMEPAD
    override fun getComponents(): Array<Component> = controllerComponents
    override fun getComponent(id: Component.Identifier?): Component? =
        controllerComponents.firstOrNull { it.identifier.name == id?.name }
    override fun getRumblers(): Array<Rumbler> = emptyArray()
    override fun poll(): Boolean = true
    override fun setEventQueueSize(size: Int) {}
    override fun getEventQueue(): EventQueue? = null
    override fun getPortType(): Controller.PortType = Controller.PortType.UNKNOWN
    override fun getPortNumber(): Int = 0
    override fun getName(): String = controllerName
}
