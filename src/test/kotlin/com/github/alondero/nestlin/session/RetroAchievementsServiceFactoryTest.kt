package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIf
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.junit.jupiter.api.Tag

@Tag("nativeRa")
class RetroAchievementsServiceFactoryTest {


    @Test
    fun `factory with forceNoOp returns NoOp regardless of native availability`() {
        val svc = RetroAchievementsServiceFactory.create(forceNoOp = true)
        assertSame(NoOpRetroAchievementsService, svc,
            "forceNoOp must return the singleton NoOp instance, not a new native one")
    }

    @Test
    fun `factory fallback returns NoOp when native library is unavailable`() {
        val svc = RetroAchievementsServiceFactory.create()
        if (!RetroAchievementsServiceFactory.isNativeLibraryAvailable()) {
            assertSame(NoOpRetroAchievementsService, svc,
                "Factory must fall back to NoOp when the native library is unavailable")
        } else {
            assertFalse(svc is NoOpRetroAchievementsService,
                "Factory must return the native service when the library is available")
        }
    }

    @Test
    fun `rcheevosVersion returns null when native library is unavailable`() {
        if (!RetroAchievementsServiceFactory.isNativeLibraryAvailable()) {
            assertEquals(null, RetroAchievementsServiceFactory.rcheevosVersion(),
                "Version must be null when the library is unavailable — matches the menu's degraded state")
        }
        val v = RetroAchievementsServiceFactory.rcheevosVersion()
        if (v != null) {
            assertTrue(v.isNotBlank(), "Version string must be non-empty when available")
        }
    }


    @Test
    @EnabledIf(NATIVE_GATE)
    fun `native service reports hard core as forced off`() {
        val svc = RetroAchievementsServiceFactory.create()
        assertTrue(svc is NativeRetroAchievementsService,
            "Test requires the native service — the @EnabledIf gate must require a loadable library")
        assertFalse(svc.isSignedIn(),
            "Service must report not-signed-in because hardcore is forced off and login is #268")
    }

    @Test
    @EnabledIf(NATIVE_GATE)
    fun `native prepareGame with unsigned-in user returns false`() {
        val svc = RetroAchievementsServiceFactory.create() as NativeRetroAchievementsService
        val info = GameSessionInfo(
            displayName = "fixture",
            virtualFilename = "fixture.nes",
            sourcePath = null,
            romBytes = ByteArray(32) { 0x4E },
            nesHash = null,
            region = com.github.alondero.nestlin.Region.NTSC,
        )
        assertFalse(svc.prepareGame(info, 1000L),
            "prepareGame must return false when no user is signed in (the no-network shim makes login impossible in #267)")
    }

    @Test
    @EnabledIf(NATIVE_GATE)
    fun `native evaluateFrame before prepareGame is a safe no-op`() {
        val svc = RetroAchievementsServiceFactory.create() as NativeRetroAchievementsService
        svc.evaluateFrame(0L)
        svc.evaluateFrame(Long.MAX_VALUE)
        assertFalse(svc.serializeProgress()?.isNotEmpty() ?: false,
            "serializeProgress must return null or empty when no game is loaded")
    }

    @Test
    @EnabledIf(NATIVE_GATE)
    fun `native serializeProgress before prepareGame returns null`() {
        val svc = RetroAchievementsServiceFactory.create() as NativeRetroAchievementsService
        assertEquals(null, svc.serializeProgress(),
            "Progress must be empty before any game is prepared — matches the document contract")
    }

    @Test
    @EnabledIf(NATIVE_GATE)
    fun `native shutdown is idempotent and never throws`() {
        val svc = RetroAchievementsServiceFactory.create() as NativeRetroAchievementsService
        svc.shutdown()
        svc.shutdown()
    }

    @Test
    @EnabledIf(NATIVE_GATE)
    fun `native unloadGame before prepareGame is a safe no-op`() {
        val svc = RetroAchievementsServiceFactory.create() as NativeRetroAchievementsService
        svc.unloadGame()
        svc.unloadGame()
    }

    @Test
    @EnabledIf(NATIVE_GATE)
    fun `native version strings are non-empty`() {
        val svc = RetroAchievementsServiceFactory.create() as NativeRetroAchievementsService
        assertTrue(svc.rcheevosVersion.isNotBlank(),
            "rcheevos version string must be non-empty — the menu surfaces it")
        assertTrue(svc.facadeVersion.isNotBlank(),
            "facade version string must be non-empty — the menu surfaces it")
    }


}

private const val NATIVE_GATE =
    "com.github.alondero.nestlin.session.RetroAchievementsServiceFactoryTestKt#nativeLibraryIsPresent"

fun nativeLibraryIsPresent(): Boolean {
    if (System.getProperty("nestlin.test.nativeRa") != "true") return false
    check(RetroAchievementsServiceFactory.isNativeLibraryAvailable()) {
        "Native RetroAchievements library required by testNativeRa but unavailable; " +
            "build the native library and check the [RA] loader diagnostic above"
    }
    return true
}
