package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.atomic.AtomicInteger

class GameSessionCoordinatorTest {

    private val romPath: Path = TestRoms.nestestPath()

    private val prepareTimeoutMs: Long = GameSessionCoordinator.DEFAULT_PREPARE_TIMEOUT_MS

    private fun expectedInfo(nestlin: Nestlin, timeoutMs: Long = prepareTimeoutMs): Pair<GameSessionInfo, Long> {
        val rom = nestlin.loadedRom!!
        return GameSessionInfo.fromLegacy(rom, Region.NTSC) to timeoutMs
    }

    private fun coordinator(
        nestlin: Nestlin = Nestlin(),
        service: FakeRetroAchievementsService = FakeRetroAchievementsService(),
        hooks: GameSessionHooks = GameSessionHooks.NONE,
        placardController: RaBootPlacardController = RaBootPlacardController(),
        notificationController: RaNotificationController = RaNotificationController(),
        prepareTimeoutMillis: Long = prepareTimeoutMs,
    ): Pair<GameSessionCoordinator, FakeRetroAchievementsService> {
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            hooks = hooks,
            placardController = placardController,
            notificationController = notificationController,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMillis,
        )
        return coord to service
    }


    @Test
    fun `loadRom from fresh state fires the documented ordering`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)

        assertNotNull(nestlin.loadedRom)
        assertEquals(romPath, nestlin.loadedRom!!.sourcePath)
        val (expected, timeout) = expectedInfo(nestlin)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.PrepareGame(expected, timeout),
        )
    }

    @Test
    fun `loadRom replaces an existing ROM with unload-then-prepare`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        val firstInfo = fake.lastPreparedInfo
        fake.calls.clear()

        coord.loadRom(romPath)

        val (expected, timeout) = expectedInfo(nestlin)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.UnloadGame,
            FakeRetroAchievementsService.Call.PrepareGame(expected, timeout),
        )
        assertNotNull(firstInfo)
    }

    @Test
    fun `loadRom with prepareGame returning false still installs the ROM`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin, FakeRetroAchievementsService(prepareGameResult = false))
        coord.loadRom(romPath)

        assertNotNull(nestlin.loadedRom)
        val (expected, timeout) = expectedInfo(nestlin)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.PrepareGame(expected, timeout),
        )
    }

    @Test
    fun `loadRom absorbs a thrown prepareGame`() {
        val nestlin = Nestlin()
        val boom = RuntimeException("network unreachable")
        val (coord, fake) = coordinator(
            nestlin,
            FakeRetroAchievementsService(prepareGameException = boom),
        )
        coord.loadRom(romPath)

        assertNotNull(nestlin.loadedRom)
        val (expected, timeout) = expectedInfo(nestlin)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.PrepareGameFailed(expected, timeout),
        )
    }


    @Test
    fun `loadBytes installs a ROM without a source path`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        val bytes = TestRoms.nestestBytes()

        coord.loadBytes(bytes, "synthesised")

        assertNotNull(nestlin.loadedRom)
        assertNull(nestlin.loadedRom!!.sourcePath)
        val (expected, timeout) = expectedInfo(nestlin)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.PrepareGame(expected, timeout),
        )
    }


    @Test
    fun `powerReset with a path-based ROM unloads, reloads, and re-prepares`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()

        coord.powerReset()

        val (expected, timeout) = expectedInfo(nestlin)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.UnloadGame,
            FakeRetroAchievementsService.Call.PrepareGame(expected, timeout),
        )
    }

    @Test
    fun `powerReset with bytes-only ROM still fires the full service sequence`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadBytes(TestRoms.nestestBytes())
        fake.calls.clear()

        coord.powerReset()

        val (expected, timeout) = expectedInfo(nestlin)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.UnloadGame,
            FakeRetroAchievementsService.Call.PrepareGame(expected, timeout),
        )
    }

    @Test
    fun `powerReset without a loaded ROM is a no-op`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.powerReset()
        assertEquals(0, fake.calls.size)
    }


    @Test
    fun `softReset resets the runtime without unloading the game`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()

        coord.softReset()

        fake.assertCallsInOrder(FakeRetroAchievementsService.Call.ResetRuntime)
    }

    @Test
    fun `softReset without a loaded ROM is a CPU-only reset`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.softReset()
        fake.assertCallsInOrder(FakeRetroAchievementsService.Call.ResetRuntime)
    }


    @Test
    fun `unloadRom clears the ROM and unloads the service`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()

        coord.unloadRom()

        assertNull(nestlin.loadedRom)
        fake.assertCallsInOrder(FakeRetroAchievementsService.Call.UnloadGame)
    }

    @Test
    fun `unloadRom forwards to the service even when no ROM is loaded`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.unloadRom()
        coord.unloadRom()
        assertEquals(2, fake.calls.size)
        assertEquals(listOf(
            FakeRetroAchievementsService.Call.UnloadGame,
            FakeRetroAchievementsService.Call.UnloadGame,
        ), fake.calls)
    }

    @Test
    fun `shutdown unloads the active game and tears down the service`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()

        coord.shutdown()

        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.UnloadGame,
            FakeRetroAchievementsService.Call.Shutdown,
        )
    }

    @Test
    fun `shutdown without a loaded ROM still tears down the service`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.shutdown()
        fake.assertCallsInOrder(FakeRetroAchievementsService.Call.Shutdown)
    }

    @Test
    fun `shutdown is idempotent`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.shutdown()
        coord.shutdown()
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.Shutdown,
        )
    }


    @Test
    fun `captureProgress returns null when no ROM is loaded`() {
        val nestlin = Nestlin()
        val (coord, _) = coordinator(nestlin)
        assertNull(coord.captureProgress())
    }

    @Test
    fun `captureProgress returns the service bytes when a game is prepared`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)

        val progress = coord.captureProgress()
        assertNotNull(progress)
        assertEquals(3, progress!!.size)
        assertEquals(0x52.toByte(), progress[0])
        assertEquals(0x41.toByte(), progress[1])
        val (expected, timeout) = expectedInfo(nestlin)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.PrepareGame(expected, timeout),
            FakeRetroAchievementsService.Call.SerializeProgress(1),
        )
    }

    @Test
    fun `restoreProgress is a no-op when no ROM is loaded`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.restoreProgress(byteArrayOf(1, 2, 3))
        assertEquals(0, fake.calls.size)
    }

    @Test
    fun `restoreProgress forwards bytes to the service`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()

        val payload = byteArrayOf(0x11, 0x22, 0x33)
        coord.restoreProgress(payload)

        assertSame(payload, fake.lastRestoredProgress)
    }

    @Test
    fun `restoreProgress accepts null to reset the runtime`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()

        coord.restoreProgress(null)

        assertNull(fake.lastRestoredProgress)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.RestoreProgress(null),
        )
    }

    @Test
    fun `evaluateFrame is a no-op when no ROM is loaded`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.evaluateFrame(42L)
        assertEquals(0, fake.calls.size)
    }

    @Test
    fun `evaluateFrame forwards to the service when a game is prepared`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()

        coord.evaluateFrame(0L)
        coord.evaluateFrame(1L)
        coord.evaluateFrame(2L)

        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.EvaluateFrame(0L),
            FakeRetroAchievementsService.Call.EvaluateFrame(1L),
            FakeRetroAchievementsService.Call.EvaluateFrame(2L),
        )
    }


    @Test
    fun `loadRom fires before-and-after hooks around the service sequence`() {
        val nestlin = Nestlin()
        val counts = HookCounter()
        val hooks = GameSessionHooks(
            onBeforeRomChange = { counts.before++ },
            onAfterRomChange = { counts.after++ },
            onServiceCallStart = { counts.serviceStart++ },
            onServiceCallEnd = { counts.serviceEnd++ },
        )
        val (coord, fake) = coordinator(nestlin, hooks = hooks)
        coord.loadRom(romPath)

        assertEquals(1, counts.before)
        assertEquals(1, counts.after)
        assertEquals(4, counts.serviceStart)
        assertEquals(4, counts.serviceEnd)
        assertTrue(fake.calls.any { it is FakeRetroAchievementsService.Call.PrepareGame })
    }

    @Test
    fun `softReset does not fire onBefore-or-onAfter hooks`() {
        val nestlin = Nestlin()
        val counts = HookCounter()
        val (coord, _) = coordinator(nestlin, hooks = GameSessionHooks(
            onBeforeRomChange = { counts.before++ },
            onAfterRomChange = { counts.after++ },
        ))
        coord.loadRom(romPath)
        counts.before = 0; counts.after = 0

        coord.softReset()

        assertEquals(0, counts.before)
        assertEquals(0, counts.after)
    }

    @Test
    fun `onBeforeRomChange fires before any battery or service work`() {
        val nestlin = Nestlin()
        val fake = FakeRetroAchievementsService()
        val serviceCallsAtBefore = AtomicInteger(0)
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = fake,
            hooks = GameSessionHooks(
                onBeforeRomChange = { serviceCallsAtBefore.set(fake.calls.size) },
            ),
        )
        coord.loadRom(romPath)

        assertEquals(0, serviceCallsAtBefore.get())
    }

    @Test
    fun `onAfterRomChange receives the freshly loaded LoadedRom`() {
        val nestlin = Nestlin()
        var captured: LoadedRom? = null
        val (coord, _) = coordinator(
            nestlin,
            hooks = GameSessionHooks(onAfterRomChange = { captured = it }),
        )
        coord.loadRom(romPath)
        assertSame(nestlin.loadedRom, captured)
    }

    @Test
    fun `unloadRom passes null to onAfterRomChange`() {
        val nestlin = Nestlin()
        var captured: LoadedRom? = nestlin.loadedRom
        val (coord, _) = coordinator(
            nestlin,
            hooks = GameSessionHooks(onAfterRomChange = { captured = it }),
        )
        coord.loadRom(romPath)
        coord.unloadRom()
        assertNull(captured)
    }

    @Test
    fun `shutdown does not fire onAfterRomChange`() {
        val nestlin = Nestlin()
        var afterCount = 0
        val (coord, _) = coordinator(
            nestlin,
            hooks = GameSessionHooks(onAfterRomChange = { afterCount++ }),
        )
        coord.loadRom(romPath)
        coord.shutdown()
        assertEquals(1, afterCount)
    }


    @Test
    fun `prepareGame is called with the configured budget`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(
            nestlin,
            prepareTimeoutMillis = 2_500L,
        )
        coord.loadRom(romPath)
        assertEquals(2_500L, fake.lastPrepareTimeoutMs)
    }

    @Test
    fun `signed-out load publishes SignedOut and never gameSummary`() {
        val nestlin = Nestlin()
        val placard = RaBootPlacardController()
        val service = UnsignedInFakeService()
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            hooks = GameSessionHooks.NONE,
            placardController = placard,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMs,
        )
        coord.loadRom(romPath)
        assertEquals(1, placard.recordedEvents.size)
        val event = placard.recordedEvents.single()
        assertTrue(event is BootPlacardEvent.SignedOut)
        assertEquals(0, service.gameSummaryCalls)
    }

    @Test
    fun `recognized game with core achievements publishes Recognized`() {
        val nestlin = Nestlin()
        val placard = RaBootPlacardController()
        val summary = RaGameSummary(
            gameId = 1234,
            title = "Kirby's Adventure",
            hash = "deadbeef".repeat(4),
            badgeName = "1234",
            imageUrl = "https://retroachievements.org/Images/1234.png",
            numCoreAchievements = 45,
            pointsCore = 400,
            numUnlockedAchievements = 12,
            pointsUnlocked = 100,
        )
        val service = FakeRetroAchievementsService(gameSummaryResult = summary)
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            hooks = GameSessionHooks.NONE,
            placardController = placard,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMs,
        )
        coord.loadRom(romPath)
        val event = placard.recordedEvents.single()
        assertTrue(event is BootPlacardEvent.Recognized)
        event as BootPlacardEvent.Recognized
        assertEquals(summary, event.summary)
        assertEquals(placard.generation, event.generation)
        assertNull(event.badgeImage)
    }

    @Test
    fun `recognized game with zero core achievements publishes RecognizedNoCore`() {
        val nestlin = Nestlin()
        val placard = RaBootPlacardController()
        val summary = RaGameSummary(
            gameId = 1234,
            title = "Hack or Translation",
            hash = "deadbeef".repeat(4),
            badgeName = "1234",
            imageUrl = "",
            numCoreAchievements = 0,
            pointsCore = 0,
            numUnlockedAchievements = 0,
            pointsUnlocked = 0,
        )
        val service = FakeRetroAchievementsService(gameSummaryResult = summary)
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            hooks = GameSessionHooks.NONE,
            placardController = placard,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMs,
        )
        coord.loadRom(romPath)
        val event = placard.recordedEvents.single()
        assertTrue(event is BootPlacardEvent.RecognizedNoCore)
    }

    @Test
    fun `service returning null gameSummary publishes Unrecognized`() {
        val nestlin = Nestlin()
        val placard = RaBootPlacardController()
        val service = FakeRetroAchievementsService(gameSummaryResult = null)
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            hooks = GameSessionHooks.NONE,
            placardController = placard,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMs,
        )
        coord.loadRom(romPath)
        val event = placard.recordedEvents.single()
        assertTrue(event is BootPlacardEvent.Unrecognized)
        event as BootPlacardEvent.Unrecognized
        assertNotNull(event.displayName)
        assertTrue(event.virtualFilename.endsWith(".nes"))
    }

    @Test
    fun `service prepare failure publishes ServiceUnavailable and proceeds with gameplay`() {
        val nestlin = Nestlin()
        val placard = RaBootPlacardController()
        val service = FakeRetroAchievementsService(prepareGameResult = false)
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            hooks = GameSessionHooks.NONE,
            placardController = placard,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMs,
        )
        coord.loadRom(romPath)
        assertNotNull(nestlin.loadedRom)
        val event = placard.recordedEvents.single()
        assertTrue(event is BootPlacardEvent.ServiceUnavailable)
    }

    @Test
    fun `rapid ROM switches bump the placard generation`() {
        val nestlin = Nestlin()
        val placard = RaBootPlacardController()
        val service = FakeRetroAchievementsService(gameSummaryResult = null)
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            hooks = GameSessionHooks.NONE,
            placardController = placard,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMs,
        )
        coord.loadRom(romPath)
        val genAfterFirst = placard.generation
        coord.loadRom(romPath)
        coord.loadRom(romPath)
        assertEquals(genAfterFirst + 2, placard.generation)
    }

    @Test
    fun `stale placard events are dropped by the controller`() {
        val placard = RaBootPlacardController()
        placard.bumpGeneration()
        placard.publish(BootPlacardEvent.Idle(placard.generation))
        assertEquals(1, placard.recordedEvents.size)
        placard.publish(BootPlacardEvent.Idle(0))
        assertEquals(1, placard.recordedEvents.size)
    }

    @Test
    fun `restartForAchievements preserves battery RAM across the restart`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()

        coord.restartForAchievements()

        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.UnloadGame,
            FakeRetroAchievementsService.Call.PrepareGame(
                GameSessionInfo.fromLegacy(nestlin.loadedRom!!, Region.NTSC),
                prepareTimeoutMs,
            ),
        )
    }

    @Test
    fun `restartForAchievements with no ROM loaded is a no-op`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.restartForAchievements()
        assertEquals(0, fake.calls.size)
    }

    @Test
    fun `unloadRom publishes Idle and clears the placard state`() {
        val nestlin = Nestlin()
        val placard = RaBootPlacardController()
        val service = FakeRetroAchievementsService(gameSummaryResult = null)
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            hooks = GameSessionHooks.NONE,
            placardController = placard,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMs,
        )
        coord.loadRom(romPath)
        coord.unloadRom()
        val last = placard.recordedEvents.last()
        assertTrue(last is BootPlacardEvent.Idle)
    }

    private class UnsignedInFakeService : RetroAchievementsService {
        var gameSummaryCalls: Int = 0
        override fun isSignedIn(): Boolean = false
        override fun prepareGame(sessionInfo: GameSessionInfo, timeoutMillis: Long): Boolean = false
        override fun evaluateFrame(frameIndex: Long) = Unit
        override fun resetRuntime() = Unit
        override fun serializeProgress(): ByteArray? = null
        override fun restoreProgress(progress: ByteArray?) = Unit
        override fun unloadGame() = Unit
        override fun shutdown() = Unit
        override fun gameSummary(): RaGameSummary? {
            gameSummaryCalls++
            return null
        }
        override fun achievementListSnapshot(): RaAchievementListSnapshot? = null
    }


    @Test
    fun `loadRom surfaces an I-O error from the underlying load`() {
        val nestlin = Nestlin()
        val (coord, _) = coordinator(nestlin)
        val tmp = java.nio.file.Files.createTempDirectory("nestlin-coord-test-")
        val missing = tmp.resolve("definitely-not-here.nes")
        assertThrowsWithMessage<java.io.IOException>("definitely-not-here.nes") {
            coord.loadRom(missing)
        }
    }

    private class HookCounter {
        var before: Int = 0
        var after: Int = 0
        var serviceStart: Int = 0
        var serviceEnd: Int = 0
    }


    @Test
    fun `evaluateFrameNext increments the frame counter monotonically`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)
        coord.loadRom(romPath)
        fake.calls.clear()
        coord.evaluateFrameNext()
        coord.evaluateFrameNext()
        coord.evaluateFrameNext()
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.EvaluateFrame(0L),
            FakeRetroAchievementsService.Call.EvaluateFrame(1L),
            FakeRetroAchievementsService.Call.EvaluateFrame(2L),
        )
    }

    @Test
    fun `evaluateFrameNext is a no-op when no ROM is loaded`() {
        val (coord, fake) = coordinator()
        coord.evaluateFrameNext()
        assertEquals(0, fake.calls.size)
    }

    @Test
    fun `loadRom installs the memory reader`() {
        val (coord, fake) = coordinator()
        coord.loadRom(romPath)
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.InstallMemoryReader,
            FakeRetroAchievementsService.Call.GameSummary,
        )
    }

    @Test
    fun `loadRom clears the notification controller`() {
        val nestlin = Nestlin()
        val controller = RaNotificationController()
        val (coord, _) = coordinator(nestlin, notificationController = controller)
        controller.publishUnlock(1, "Test", "desc", 5, "", nowMillis = 0L)
        controller.publishSystem(SystemSeverity.INFO, "Offline", nowMillis = 0L)
        assertTrue(controller.hasPending)
        coord.loadRom(romPath)
        assertTrue(!controller.hasPending)
        assertEquals(0, controller.pendingUnlocks.size)
        assertNull(controller.currentSystem)
    }

    @Test
    fun `unloadRom clears the notification controller`() {
        val controller = RaNotificationController()
        val (coord, _) = coordinator(notificationController = controller)
        coord.loadRom(romPath)
        controller.publishUnlock(1, "Test", "desc", 5, "", nowMillis = 0L)
        assertTrue(controller.hasPending)
        coord.unloadRom()
        assertTrue(!controller.hasPending)
    }

    @Test
    fun `prepareServiceForCurrent resets frame counter for a new ROM`() {
        val (coord, fake) = coordinator()
        coord.loadRom(romPath)
        coord.evaluateFrameNext()
        coord.evaluateFrameNext()
        coord.loadRom(romPath)
        fake.calls.clear()
        coord.evaluateFrameNext()
        fake.assertCallsInOrder(
            FakeRetroAchievementsService.Call.EvaluateFrame(0L),
        )
    }

    @Test
    fun `powerReset clears the notification controller`() {
        val controller = RaNotificationController()
        val (coord, _) = coordinator(notificationController = controller)
        coord.loadRom(romPath)
        controller.publishUnlock(1, "Test", "desc", 5, "", nowMillis = 0L)
        assertTrue(controller.hasPending)
        coord.powerReset()
        assertTrue(!controller.hasPending)
    }
}
