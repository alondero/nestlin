package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Nestlin
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class SessionLazyInitRegressionTest {

    @Test
    fun `achievements controller and coordinator can share a service without a back-reference`() {
        val service: RetroAchievementsService = NoOpRetroAchievementsService
        val controller = RaAchievementsController(
            service = service,
            signInState = { RaSignInState.SignedOut },
            loadedRomInfo = { null },
        )
        val coordinator = GameSessionCoordinator(
            nestlin = Nestlin(),
            service = service,
            achievementsController = controller,
        )
        assertSame(controller, coordinator.achievementsController)
        assertSame(service, coordinator.service)
    }

    @Test
    fun `two lazy fields that share a service and one references the other do not cycle`() {
        val raService: RetroAchievementsService by lazy { NoOpRetroAchievementsService }

        val achievementsControllerLazy: RaAchievementsController by lazy {
            RaAchievementsController(
                service = raService,
                signInState = { RaSignInState.SignedOut },
                loadedRomInfo = { null },
            )
        }

        val sessionCoordinator: GameSessionCoordinator by lazy {
            GameSessionCoordinator(
                nestlin = Nestlin(),
                service = raService,
                achievementsController = achievementsControllerLazy,
            )
        }

        val coord = sessionCoordinator
        val ctrl = achievementsControllerLazy

        assertNotNull(coord)
        assertNotNull(ctrl)
        assertSame(ctrl, coord.achievementsController)
        assertSame(raService, coord.service)
    }

    @Test
    fun `NestlinApplication exposes a separate raService lazy field`() {
        val cls = Class.forName("com.github.alondero.nestlin.ui.NestlinApplication")
        val declaredFieldNames = cls.declaredFields.map { it.name }
        val delegateField = try {
            cls.getDeclaredField("raService\$delegate")
        } catch (e: NoSuchFieldException) {
            null
        }
        assertNotNull(delegateField,
            "NestlinApplication must declare a 'raService' by lazy to break the " +
                "sessionCoordinator <-> achievementsControllerLazy cycle. " +
                "Declared fields: $declaredFieldNames")
        val isLazyType = delegateField!!.type.name.contains("Lazy")
        org.junit.jupiter.api.Assertions.assertTrue(isLazyType,
            "raService\$delegate must back a by lazy; found type ${delegateField.type}")
    }
}
