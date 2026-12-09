package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Nestlin
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GameSessionCoordinatorShutdownIdempotencyTest {

    @Test
    fun `shutdown is idempotent across consecutive calls`() {
        val nestlin = Nestlin()
        val (coord, fake) = coordinator(nestlin)

        coord.shutdown()
        val callsAfterFirst = fake.calls.toList()

        assertDoesNotThrow { coord.shutdown() }

        assertEquals(callsAfterFirst, fake.calls,
            "second shutdown() must not produce additional service calls")
    }

    private fun coordinator(
        nestlin: Nestlin = Nestlin(),
        service: FakeRetroAchievementsService = FakeRetroAchievementsService(),
        prepareTimeoutMillis: Long = GameSessionCoordinator.DEFAULT_PREPARE_TIMEOUT_MS,
    ): Pair<GameSessionCoordinator, FakeRetroAchievementsService> {
        val coord = GameSessionCoordinator(
            nestlin = nestlin,
            service = service,
            romHasher = Sha256RomHasher,
            prepareTimeoutMillis = prepareTimeoutMillis,
        )
        return coord to service
    }
}
