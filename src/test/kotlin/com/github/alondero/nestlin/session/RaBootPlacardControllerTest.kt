package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList

class RaBootPlacardControllerTest {

    @Test
    fun `bumpGeneration advances the counter monotonically`() {
        val controller = RaBootPlacardController()
        val gen0 = controller.generation
        val gen1 = controller.bumpGeneration()
        val gen2 = controller.bumpGeneration()
        assertEquals(gen0 + 1, gen1)
        assertEquals(gen0 + 2, gen2)
        assertEquals(gen2, controller.generation)
    }

    @Test
    fun `events published against the current generation are accepted`() {
        val controller = RaBootPlacardController()
        controller.bumpGeneration()
        controller.publish(BootPlacardEvent.Idle(controller.generation))
        assertEquals(1, controller.recordedEvents.size)
    }

    @Test
    fun `events published against a stale generation are dropped`() {
        val controller = RaBootPlacardController()
        controller.bumpGeneration()
        controller.publish(BootPlacardEvent.Idle(0))
        assertEquals(0, controller.recordedEvents.size)
        controller.bumpGeneration()
        controller.publish(BootPlacardEvent.Idle(0))
        assertEquals(0, controller.recordedEvents.size)
        controller.publish(BootPlacardEvent.Idle(controller.generation))
        assertEquals(1, controller.recordedEvents.size)
    }

    @Test
    fun `currentEvent reflects the most recent accepted event`() {
        val controller = RaBootPlacardController()
        controller.bumpGeneration()
        val summary = RaGameSummary(
            gameId = 42,
            title = "Test Game",
            hash = "deadbeef".repeat(4),
            badgeName = "42",
            imageUrl = "https://retroachievements.org/Images/42.png",
            numCoreAchievements = 5,
            pointsCore = 50,
            numUnlockedAchievements = 2,
            pointsUnlocked = 20,
        )
        controller.publish(BootPlacardEvent.Idle(controller.generation))
        controller.publish(BootPlacardEvent.Recognized(controller.generation, summary, null))
        val current = controller.currentEvent
        assertTrue(current is BootPlacardEvent.Recognized)
        current as BootPlacardEvent.Recognized
        assertEquals(summary, current.summary)
    }

    @Test
    fun `listeners fire synchronously on the publishing thread`() {
        val controller = RaBootPlacardController()
        controller.bumpGeneration()
        val capturedThread = CopyOnWriteArrayList<Thread>()
        controller.addListener { capturedThread.add(Thread.currentThread()) }
        val callingThread = Thread.currentThread()
        controller.publish(BootPlacardEvent.Idle(controller.generation))
        assertEquals(1, capturedThread.size)
        assertSame(callingThread, capturedThread.first())
    }

    @Test
    fun `removeListener unsubscribes`() {
        val controller = RaBootPlacardController()
        controller.bumpGeneration()
        var count = 0
        val token = controller.addListener { count++ }
        controller.publish(BootPlacardEvent.Idle(controller.generation))
        controller.removeListener(token)
        controller.publish(BootPlacardEvent.Idle(controller.generation))
        assertEquals(1, count)
    }

    @Test
    fun `listener that throws does not stop other listeners`() {
        val controller = RaBootPlacardController()
        controller.bumpGeneration()
        var goodCount = 0
        controller.addListener { throw RuntimeException("listener explosion") }
        controller.addListener { goodCount++ }
        controller.publish(BootPlacardEvent.Idle(controller.generation))
        assertEquals(1, goodCount)
    }

    @Test
    fun `clear publishes Idle without bumping the generation`() {
        val controller = RaBootPlacardController()
        controller.bumpGeneration()
        val genBefore = controller.generation
        controller.clear()
        assertEquals(genBefore, controller.generation)
        val current = controller.currentEvent
        assertTrue(current is BootPlacardEvent.Idle)
        current as BootPlacardEvent.Idle
        assertEquals(genBefore, current.generation)
    }

    @Test
    fun `recognized event with badge image publishes the image alongside the summary`() {
        val controller = RaBootPlacardController()
        controller.bumpGeneration()
        val image = java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val summary = RaGameSummary(
            gameId = 1,
            title = "T",
            hash = "00".repeat(16),
            badgeName = "1",
            imageUrl = "u",
            numCoreAchievements = 1,
            pointsCore = 10,
            numUnlockedAchievements = 0,
            pointsUnlocked = 0,
        )
        controller.publish(BootPlacardEvent.Recognized(controller.generation, summary, image))
        val current = controller.currentEvent as BootPlacardEvent.Recognized
        assertSame(image, current.badgeImage)
    }
}
