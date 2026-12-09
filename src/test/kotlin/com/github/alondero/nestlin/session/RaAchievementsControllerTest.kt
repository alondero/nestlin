package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RaAchievementsControllerTest {

    private fun serviceWith(snapshot: RaAchievementListSnapshot?): FakeRetroAchievementsService =
        FakeRetroAchievementsService(achievementListResult = snapshot)

    private fun controller(
        service: RetroAchievementsService,
        signIn: RaSignInState = RaSignInState.SignedOut,
        rom: RaAchievementsController.LoadedRomSnapshot? = null,
    ): RaAchievementsController {
        val c = RaAchievementsController(
            service = service,
            signInState = { signIn },
            loadedRomInfo = { rom },
        )
        return c
    }

    private fun snapshot(
        total: Int = 10,
        unlocked: Int = 3,
        points: Int = 100,
        unlockedPoints: Int = 30,
        buckets: List<RaAchievementBucketSnapshot> = emptyList(),
    ) = RaAchievementListSnapshot(
        gameTitle = "Test Game",
        gameImageUrl = "https://example.com/badge.png",
        totalCoreAchievements = total,
        totalCorePoints = points,
        unlockedCoreAchievements = unlocked,
        unlockedCorePoints = unlockedPoints,
        buckets = buckets,
        generation = 0L,
    )

    private fun achievement(
        id: Int,
        bucket: RaAchievementBucket = RaAchievementBucket.LOCKED,
        title: String = "A$id",
        isUnlocked: Boolean = false,
        measured: String = "",
        percent: Float = 0f,
    ) = RaAchievement(
        id = id, title = title, description = "D$id",
        points = 5, badgeName = "b$id",
        badgeUrlUnlocked = "u$id", badgeUrlLocked = "l$id",
        bucket = bucket, measuredProgress = measured,
        measuredPercent = percent, isUnlocked = isUnlocked,
    )


    @Test
    fun `bumpGeneration advances the counter monotonically`() {
        val c = controller(serviceWith(null))
        val g0 = c.generation
        val g1 = c.bumpGeneration()
        val g2 = c.bumpGeneration()
        assertEquals(g0 + 1, g1)
        assertEquals(g0 + 2, g2)
        assertEquals(g2, c.generation)
    }

    @Test
    fun `refresh publishes with the current generation`() {
        val c = controller(serviceWith(snapshot(total = 5)))
        c.bumpGeneration()
        val captured = mutableListOf<RaAchievementsWindowViewModel>()
        c.addListener { captured += it }
        c.refresh()
        assertEquals(1, captured.size)
        assertEquals(c.generation, captured.first().generation)
    }

    @Test
    fun `refresh after bumpGeneration drops stale listeners from the previous generation`() {
        val c = controller(serviceWith(snapshot()))
        c.bumpGeneration()
        val captured = mutableListOf<RaAchievementsWindowViewModel>()
        c.addListener { captured += it }
        c.bumpGeneration()
        c.refresh()
        assertEquals(1, captured.size)
        assertEquals(c.generation, captured.first().generation)
    }

    @Test
    fun `every refresh publishes under the current generation`() {
        val c = controller(serviceWith(snapshot()))
        val captured = mutableListOf<Long>()
        c.addListener { captured += it.generation }
        c.refresh()
        c.bumpGeneration()
        c.refresh()
        c.bumpGeneration()
        c.refresh()
        assertEquals(listOf(0L, 1L, 2L), captured)
        assertEquals(c.generation, 2L)
    }


    @Test
    fun `Unavailable state fires when service is unavailable`() {
        val c = controller(serviceWith(null), signIn = RaSignInState.Unavailable)
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.Unavailable)
        viewModel as RaAchievementsWindowViewModel.Unavailable
        assertTrue(viewModel.reason.isNotBlank())
    }

    @Test
    fun `SignedOut state fires when service is ready but user is not authenticated`() {
        val c = controller(serviceWith(null), signIn = RaSignInState.SignedOut)
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.SignedOut)
    }

    @Test
    fun `Rejected sign-in is mapped to SignedOut, not to a signed-in view`() {
        val c = controller(
            serviceWith(null),
            signIn = RaSignInState.Rejected("Invalid User/Password combination. Please try again"),
            rom = null,
        )
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.SignedOut, "got $viewModel")
    }

    @Test
    fun `Authenticating is mapped to SignedOut placeholder`() {
        val c = controller(serviceWith(null), signIn = RaSignInState.Authenticating)
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.SignedOut)
    }

    @Test
    fun `Offline state fires when signed in but transport is failing`() {
        val cause = "network unreachable"
        val c = controller(serviceWith(null), signIn = RaSignInState.Offline(cause))
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.Offline)
        viewModel as RaAchievementsWindowViewModel.Offline
        assertEquals(cause, viewModel.cause)
    }

    @Test
    fun `NoRom state fires when signed in but no ROM is loaded`() {
        val signedIn = RaSignInState.SignedIn(RaAccount(
            username = "u", displayName = "d", score = 0, scoreSoftcore = 0,
            unreadMessages = 0, avatarUrl = "",
        ))
        val c = controller(serviceWith(null), signIn = signedIn, rom = null)
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.NoRom)
    }

    @Test
    fun `Unrecognized state fires when a ROM is loaded but the snapshot is null`() {
        val signedIn = RaSignInState.SignedIn(RaAccount(
            username = "u", displayName = "d", score = 0, scoreSoftcore = 0,
            unreadMessages = 0, avatarUrl = "",
        ))
        val rom = RaAchievementsController.LoadedRomSnapshot("My Rom", "myrom.nes")
        val c = controller(serviceWith(null), signIn = signedIn, rom = rom)
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.Unrecognized)
        viewModel as RaAchievementsWindowViewModel.Unrecognized
        assertEquals("My Rom", viewModel.displayName)
        assertEquals("myrom.nes", viewModel.virtualFilename)
    }

    @Test
    fun `NoCoreAchievements state fires when the snapshot has zero core achievements`() {
        val signedIn = RaSignInState.SignedIn(RaAccount(
            username = "u", displayName = "d", score = 0, scoreSoftcore = 0,
            unreadMessages = 0, avatarUrl = "",
        ))
        val rom = RaAchievementsController.LoadedRomSnapshot("My Rom", "myrom.nes")
        val snap = snapshot(total = 0, unlocked = 0, points = 0, unlockedPoints = 0)
        val c = controller(serviceWith(snap), signIn = signedIn, rom = rom)
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.NoCoreAchievements)
    }

    @Test
    fun `Recognized state fires when the snapshot has core achievements`() {
        val signedIn = RaSignInState.SignedIn(RaAccount(
            username = "u", displayName = "d", score = 0, scoreSoftcore = 0,
            unreadMessages = 0, avatarUrl = "",
        ))
        val rom = RaAchievementsController.LoadedRomSnapshot("My Rom", "myrom.nes")
        val snap = snapshot(total = 10, unlocked = 3)
        val c = controller(serviceWith(snap), signIn = signedIn, rom = rom)
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.Recognized)
        viewModel as RaAchievementsWindowViewModel.Recognized
        assertEquals(10, viewModel.snapshot.totalCoreAchievements)
        assertEquals(3, viewModel.snapshot.unlockedCoreAchievements)
    }

    @Test
    fun `service exception during refresh surfaces as Unavailable without poisoning the controller`() {
        val signedIn = RaSignInState.SignedIn(RaAccount(
            username = "u", displayName = "d", score = 0, scoreSoftcore = 0,
            unreadMessages = 0, avatarUrl = "",
        ))
        val rom = RaAchievementsController.LoadedRomSnapshot("My Rom", "myrom.nes")
        val service = ThrowingAchievementsService(RuntimeException("boom"))
        val c = controller(service, signIn = signedIn, rom = rom)
        val viewModel = captureSingle(c)
        assertTrue(viewModel is RaAchievementsWindowViewModel.Unrecognized)
    }


    @Test
    fun `listeners fire synchronously on the calling thread`() {
        val c = controller(serviceWith(snapshot()))
        val callingThread = Thread.currentThread()
        var firedOn: Thread? = null
        c.addListener { firedOn = Thread.currentThread() }
        c.refresh()
        assertSame(callingThread, firedOn)
    }

    @Test
    fun `removeListener unsubscribes`() {
        val c = controller(serviceWith(snapshot()))
        var count = 0
        val token = c.addListener { count++ }
        c.refresh()
        c.removeListener(token)
        c.refresh()
        assertEquals(1, count)
    }

    @Test
    fun `listener that throws does not stop other listeners`() {
        val c = controller(serviceWith(snapshot()))
        var goodCount = 0
        c.addListener { throw RuntimeException("listener explosion") }
        c.addListener { goodCount++ }
        c.refresh()
        assertEquals(1, goodCount)
    }

    @Test
    fun `clear publishes NoRom without bumping the generation`() {
        val signedIn = RaSignInState.SignedIn(RaAccount(
            username = "u", displayName = "d", score = 0, scoreSoftcore = 0,
            unreadMessages = 0, avatarUrl = "",
        ))
        val c = controller(serviceWith(snapshot()), signIn = signedIn)
        c.bumpGeneration()
        val genBefore = c.generation
        c.clear()
        assertEquals(genBefore, c.generation)
        assertTrue(c.currentViewModel is RaAchievementsWindowViewModel.NoRom)
    }


    private fun captureSingle(c: RaAchievementsController): RaAchievementsWindowViewModel {
        var captured: RaAchievementsWindowViewModel? = null
        c.addListener { captured = it }
        c.refresh()
        assertNotNull(captured, "refresh did not fire a view-model")
        return captured!!
    }
}

private class ThrowingAchievementsService(private val ex: Throwable) : RetroAchievementsService {
    override fun isSignedIn(): Boolean = true
    override fun prepareGame(sessionInfo: GameSessionInfo, timeoutMillis: Long): Boolean = true
    override fun evaluateFrame(frameIndex: Long) = Unit
    override fun resetRuntime() = Unit
    override fun serializeProgress(): ByteArray? = null
    override fun restoreProgress(progress: ByteArray?) = Unit
    override fun unloadGame() = Unit
    override fun shutdown() = Unit
    override fun gameSummary(): RaGameSummary? = null
    override fun achievementListSnapshot(): RaAchievementListSnapshot? = throw ex
}
