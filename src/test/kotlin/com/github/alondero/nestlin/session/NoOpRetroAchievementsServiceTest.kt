package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Region
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.nio.file.Paths

class NoOpRetroAchievementsServiceTest {

    private val sample = GameSessionInfo(
        displayName = "demo",
        virtualFilename = "demo.nes",
        sourcePath = Paths.get("/tmp/demo.nes"),
        romBytes = byteArrayOf(0x4E, 0x45, 0x53, 0x1A, 1, 0),
        nesHash = null,
        region = Region.NTSC,
    )

    @Test
    fun `isSignedIn always returns false`() {
        assertFalse(NoOpRetroAchievementsService.isSignedIn())
    }

    @Test
    fun `prepareGame accepts any session and reports not-ready`() {
        assertFalse(NoOpRetroAchievementsService.prepareGame(sample, timeoutMillis = 1000L))
    }

    @Test
    fun `resetRuntime is a no-op even after prepareGame`() {
        NoOpRetroAchievementsService.prepareGame(sample, timeoutMillis = 1000L)
        NoOpRetroAchievementsService.resetRuntime()
        assertFalse(NoOpRetroAchievementsService.isSignedIn())
    }

    @Test
    fun `evaluateFrame accepts any frame index without throwing`() {
        NoOpRetroAchievementsService.evaluateFrame(0L)
        NoOpRetroAchievementsService.prepareGame(sample, timeoutMillis = 1000L)
        NoOpRetroAchievementsService.evaluateFrame(42L)
        NoOpRetroAchievementsService.evaluateFrame(Long.MAX_VALUE)
    }

    @Test
    fun `serializeProgress returns null with or without a prepared game`() {
        assertNull(NoOpRetroAchievementsService.serializeProgress())
        NoOpRetroAchievementsService.prepareGame(sample, 1000L)
        assertNull(NoOpRetroAchievementsService.serializeProgress())
    }

    @Test
    fun `restoreProgress accepts any buffer including null without throwing`() {
        NoOpRetroAchievementsService.restoreProgress(null)
        NoOpRetroAchievementsService.restoreProgress(ByteArray(0))
        NoOpRetroAchievementsService.restoreProgress(byteArrayOf(1, 2, 3))
    }

    @Test
    fun `gameSummary returns null with or without a prepared game`() {
        assertNull(NoOpRetroAchievementsService.gameSummary())
        NoOpRetroAchievementsService.prepareGame(sample, 1000L)
        assertNull(NoOpRetroAchievementsService.gameSummary())
    }

    @Test
    fun `unloadGame is idempotent and never throws`() {
        NoOpRetroAchievementsService.unloadGame()
        NoOpRetroAchievementsService.prepareGame(sample, 1000L)
        NoOpRetroAchievementsService.unloadGame()
        NoOpRetroAchievementsService.unloadGame()
    }

    @Test
    fun `shutdown is idempotent and never throws`() {
        NoOpRetroAchievementsService.shutdown()
        NoOpRetroAchievementsService.shutdown()
    }

    @Test
    fun `no method retains state across calls`() {
        NoOpRetroAchievementsService.prepareGame(sample, 1000L)
        NoOpRetroAchievementsService.evaluateFrame(7L)
        NoOpRetroAchievementsService.resetRuntime()
        val afterFirst = NoOpRetroAchievementsService.serializeProgress()
        NoOpRetroAchievementsService.unloadGame()

        NoOpRetroAchievementsService.prepareGame(sample, 1000L)
        NoOpRetroAchievementsService.evaluateFrame(7L)
        NoOpRetroAchievementsService.resetRuntime()
        val afterSecond = NoOpRetroAchievementsService.serializeProgress()

        assertNull(afterFirst)
        assertNull(afterSecond)
        assertEquals(afterFirst, afterSecond)
    }
}
