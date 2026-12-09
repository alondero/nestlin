package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RaNotificationControllerTest {

    @Test
    fun `empty controller returns null and reports no pending`() {
        val c = RaNotificationController()
        assertNull(c.visibleAt(0L))
        assertTrue(!c.hasPending)
    }

    @Test
    fun `single unlock is visible until its 5s window expires`() {
        val c = RaNotificationController()
        c.publishUnlock(
            achievementId = 1,
            title = "First Blood",
            description = "Defeat your first enemy",
            points = 5,
            badgeUrl = "",
            nowMillis = 0L,
        )
        assertNotNull(c.visibleAt(0L))
        assertNotNull(c.visibleAt(4_999L))
        assertNull(c.visibleAt(5_000L))
    }

    @Test
    fun `three unlocks in same frame are visible in FIFO order with full 5s each`() {
        val c = RaNotificationController()
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        c.publishUnlock(2, "B", "", 2, "", nowMillis = 0L)
        c.publishUnlock(3, "C", "", 3, "", nowMillis = 0L)

        val first = c.visibleAt(0L) as UnlockNotification
        assertEquals(1, first.achievementId)
        val second = c.visibleAt(5_000L) as UnlockNotification
        assertEquals(2, second.achievementId)
        val third = c.visibleAt(10_000L) as UnlockNotification
        assertEquals(3, third.achievementId)
        assertNull(c.visibleAt(15_000L))
    }

    @Test
    fun `system message replaces other system messages without touching unlock queue`() {
        val c = RaNotificationController()
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        c.publishSystem(SystemSeverity.INFO, "Offline", nowMillis = 0L)
        val first = c.visibleAt(0L) as SystemNotification
        assertEquals("Offline", first.message)
        c.publishSystem(SystemSeverity.ERROR, "Server error", nowMillis = 1_000L)
        val second = c.visibleAt(1_500L) as SystemNotification
        assertEquals("Server error", second.message)
        val stillSystem = c.visibleAt(4_999L) as SystemNotification
        assertEquals("Server error", stillSystem.message)
    }

    @Test
    fun `system message does NOT displace an unlock mid-window`() {
        val c = RaNotificationController()
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        c.publishSystem(SystemSeverity.INFO, "Reconnected", nowMillis = 1_000L)
        val at0 = c.visibleAt(0L) as UnlockNotification
        assertEquals(1, at0.achievementId)
        val at1500 = c.visibleAt(1_500L) as SystemNotification
        assertEquals("Reconnected", at1500.message)
        val at4000 = c.visibleAt(4_000L) as UnlockNotification
        assertEquals(1, at4000.achievementId)
    }

    @Test
    fun `markRomChange clears unlocks and system slot`() {
        val c = RaNotificationController()
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        c.publishSystem(SystemSeverity.INFO, "Offline", nowMillis = 0L)
        assertTrue(c.hasPending)
        c.markRomChange()
        assertTrue(!c.hasPending)
        assertNull(c.visibleAt(0L))
        assertEquals(0, c.pendingUnlocks.size)
        assertNull(c.currentSystem)
    }

    @Test
    fun `clearUnlocks drops only the queue, not the system slot`() {
        val c = RaNotificationController()
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        c.publishSystem(SystemSeverity.INFO, "Offline", nowMillis = 0L)
        c.clearUnlocks()
        assertTrue(!c.hasPending || c.currentSystem != null)
        assertEquals(0, c.pendingUnlocks.size)
        assertNotNull(c.currentSystem)
    }

    @Test
    fun `clearSystem drops only the system slot, not the unlock queue`() {
        val c = RaNotificationController()
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        c.publishSystem(SystemSeverity.INFO, "Offline", nowMillis = 0L)
        c.clearSystem()
        assertNull(c.currentSystem)
        assertEquals(1, c.pendingUnlocks.size)
        assertNotNull(c.visibleAt(0L))
    }

    @Test
    fun `pendingUnlocks is a snapshot copy`() {
        val c = RaNotificationController()
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        val snapshot = c.pendingUnlocks
        c.publishUnlock(2, "B", "", 2, "", nowMillis = 0L)
        assertEquals(1, snapshot.size)
        assertEquals(2, c.pendingUnlocks.size)
    }

    @Test
    fun `visibleAt pops expired unlocks as a side effect`() {
        val c = RaNotificationController()
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        c.publishUnlock(2, "B", "", 2, "", nowMillis = 0L)
        assertEquals(2, (c.visibleAt(5_000L) as UnlockNotification).achievementId)
        assertEquals(2, (c.visibleAt(5_001L) as UnlockNotification).achievementId)
        assertNull(c.visibleAt(10_001L))
    }

    @Test
    fun `default durations match the issue AC`() {
        assertEquals(5_000L, RaNotificationController.DEFAULT_UNLOCK_DURATION_MS)
        assertEquals(2_500L, RaNotificationController.DEFAULT_SYSTEM_INFO_MS)
        assertEquals(4_000L, RaNotificationController.DEFAULT_SYSTEM_ERROR_MS)
    }

    @Test
    fun `custom unlock duration honoured`() {
        val c = RaNotificationController(unlockDurationMillis = 1_000L)
        c.publishUnlock(1, "A", "", 1, "", nowMillis = 0L)
        assertNotNull(c.visibleAt(999L))
        assertNull(c.visibleAt(1_000L))
    }

    @Test
    fun `empty unlock queue with active system still shows system`() {
        val c = RaNotificationController()
        c.publishSystem(SystemSeverity.ERROR, "Server down", nowMillis = 0L)
        assertSame(c.currentSystem, c.visibleAt(0L))
    }
}