package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Tag

@Tag("nativeRa")
class RaFacadeBindingsTest {

    @Test
    fun `loader returns null when library is absent or corrupt`() {
        val bindings = RaFacadeBindings.load()
        if (System.getProperty("nestlin.test.nativeRa") != "true") {
            assertNull(bindings,
                "Loader must return null when no native library is on the classpath")
        }
        if (System.getProperty("nestlin.test.nativeRa") == "true") {
            assertNotNull(bindings,
                "Loader must return a non-null binding when the native library is on the classpath")
        }
    }

    @Test
    fun `RaEvent structure can be instantiated`() {
        val ev = RaEvent()
        assertEquals(0, ev.type)
        assertEquals(0, ev.achievementId)
        assertTrue(ev.achievementTitle.size == RaEvent.RA_FACADE_TITLE_MAX)
        assertTrue(ev.achievementDescription.size == RaEvent.RA_FACADE_DESCRIPTION_MAX)
        assertTrue(ev.achievementBadge.size == RaEvent.RA_FACADE_BADGE_MAX)
        assertTrue(ev.serverErrorMessage.size == RaEvent.RA_FACADE_ERROR_MAX)
    }

    @Test
    fun `RaGameInfo structure can be instantiated`() {
        val info = RaGameInfo()
        assertEquals(0, info.state)
        assertEquals(0, info.gameId)
        assertEquals(0, info.hasAchievements)
        assertEquals(0, info.hasLeaderboards)
        assertEquals(0, info.hardcoreEnabled)
    }

    @Test
    fun `RaStatus constants match the documented C enum`() {
        assertEquals(0, RaStatus.OK)
        assertEquals(-1, RaStatus.ERR_NULL_HANDLE)
        assertEquals(-2, RaStatus.ERR_INVALID_ARG)
        assertEquals(-3, RaStatus.ERR_BUFFER_TOO_SMALL)
        assertEquals(-4, RaStatus.ERR_NO_GAME)
        assertEquals(-5, RaStatus.ERR_LIBRARY_STATE)
        assertEquals(-6, RaStatus.ERR_NOT_SIGNED_IN)
        assertEquals(-7, RaStatus.ERR_INTERNAL)
        assertEquals(-8, RaStatus.ERR_DESTROYED)
    }

    @Test
    fun `RaLoadState constants match the documented C enum`() {
        assertEquals(0, RaLoadState.IDLE)
        assertEquals(1, RaLoadState.AWAITING_LOGIN)
        assertEquals(2, RaLoadState.IDENTIFYING)
        assertEquals(3, RaLoadState.STARTING)
        assertEquals(4, RaLoadState.READY)
        assertEquals(5, RaLoadState.FAILED)
        assertEquals(6, RaLoadState.ABORTED)
    }

    @Test
    fun `RaEventType constants match the documented C enum`() {
        assertEquals(0, RaEventType.NONE)
        assertEquals(1, RaEventType.ACHIEVEMENT_TRIGGERED)
        assertEquals(14, RaEventType.GAME_COMPLETED)
        assertEquals(15, RaEventType.RESET)
        assertEquals(16, RaEventType.SERVER_ERROR)
    }
}
