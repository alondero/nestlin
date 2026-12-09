package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.testutil.failTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("nativeRa")
class NativeRetroAchievementsServiceBareShutdownTest {

    @Test
    fun `destroy on a bare client does not crash`() {
        val lib = RaFacadeBindings.load() ?: return
        assertNotNull(lib)
        val handle = lib.ra_facade_create(null, null)
        if (handle == null) failTest("ra_facade_create returned null")
        val firstDestroy = lib.ra_facade_destroy(handle)
        val secondDestroy = lib.ra_facade_destroy(handle)
        assertEquals(RaStatus.OK, firstDestroy,
            "first destroy on a bare client must return RA_OK (post-rcheevos patch)")
        assertEquals(RaStatus.OK, secondDestroy,
            "second destroy on a bare client must return RA_OK (idempotency)")
    }
}
