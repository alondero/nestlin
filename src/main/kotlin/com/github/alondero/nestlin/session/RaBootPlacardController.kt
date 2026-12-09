package com.github.alondero.nestlin.session

import java.awt.image.BufferedImage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

class RaBootPlacardController {

    private val latest: AtomicReference<BootPlacardEvent> =
        AtomicReference(BootPlacardEvent.Idle(generation = 0))

    private val events: MutableList<BootPlacardEvent> = mutableListOf()

    private val listeners: CopyOnWriteArrayList<(BootPlacardEvent) -> Unit> = CopyOnWriteArrayList()

    @Volatile private var currentGeneration: Long = 0L

    val generation: Long get() = currentGeneration

    val currentEvent: BootPlacardEvent get() = latest.get()

    val recordedEvents: List<BootPlacardEvent> get() = events.toList()

    fun addListener(listener: (BootPlacardEvent) -> Unit): ListenerToken {
        listeners += listener
        return ListenerToken(listener)
    }

    fun removeListener(token: ListenerToken) {
        listeners.remove(token.listener)
    }

    fun bumpGeneration(): Long {
        currentGeneration += 1
        return currentGeneration
    }

    fun publish(event: BootPlacardEvent) {
        if (event.generation != currentGeneration) return
        synchronized(events) { events += event }
        latest.set(event)
        for (l in listeners) {
            try {
                l(event)
            } catch (e: Exception) {
                System.err.println("[RA] Boot-placard listener threw: ${e.javaClass.simpleName}")
            }
        }
    }

    fun clear() {
        val gen = currentGeneration
        val idle = BootPlacardEvent.Idle(generation = gen)
        synchronized(events) { events += idle }
        latest.set(idle)
        for (l in listeners) {
            try { l(idle) } catch (_: Exception) {}
        }
    }

    data class ListenerToken internal constructor(internal val listener: (BootPlacardEvent) -> Unit)
}

sealed interface BootPlacardEvent {
    val generation: Long

    data class Idle(override val generation: Long) : BootPlacardEvent

    data class SignedOut(override val generation: Long) : BootPlacardEvent

    data class ServiceUnavailable(override val generation: Long, val cause: String) : BootPlacardEvent

    data class Recognized(
        override val generation: Long,
        val summary: RaGameSummary,
        val badgeImage: BufferedImage?,
    ) : BootPlacardEvent

    data class RecognizedNoCore(
        override val generation: Long,
        val summary: RaGameSummary,
    ) : BootPlacardEvent

    data class Unrecognized(
        override val generation: Long,
        val displayName: String,
        val virtualFilename: String,
    ) : BootPlacardEvent
}
