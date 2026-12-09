package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NativeRetroAchievementsServiceDispatchTest {

    @Test
    fun `dispatchAchievementEvent fires the listener with the achievement id`() {
        val seen = mutableListOf<RaAchievementEvent>()
        val listener: (RaAchievementEvent) -> Unit = { seen += it }
        dispatchAchievementEvent(listener, achievementId = 42)
        assertEquals(1, seen.size)
        assertEquals(42, seen.first().achievementId)
    }

    @Test
    fun `dispatchAchievementEvent fires multiple times when invoked repeatedly`() {
        var count = 0
        val listener: (RaAchievementEvent) -> Unit = { count++ }
        dispatchAchievementEvent(listener, achievementId = 1)
        dispatchAchievementEvent(listener, achievementId = 2)
        dispatchAchievementEvent(listener, achievementId = 3)
        assertEquals(3, count)
    }

    @Test
    fun `dispatchAchievementEvent is a no-op when listener is null`() {
        dispatchAchievementEvent(null, achievementId = 0)
        dispatchAchievementEvent(null, achievementId = 12345)
    }

    @Test
    fun `dispatchAchievementEvent catches a throwing listener and does not propagate`() {
        val exploding: (RaAchievementEvent) -> Unit = { throw IllegalStateException("listener exploded") }
        dispatchAchievementEvent(exploding, achievementId = 1)
    }
}