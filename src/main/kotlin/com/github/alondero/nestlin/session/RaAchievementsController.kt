package com.github.alondero.nestlin.session

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

class RaAchievementsController(
    private val service: RetroAchievementsService,
    private val signInState: () -> RaSignInState,
    private val loadedRomInfo: () -> LoadedRomSnapshot?,
) {

    data class LoadedRomSnapshot(
        val displayName: String,
        val virtualFilename: String,
    )

    @Volatile private var currentGeneration: Long = 0L

    val generation: Long get() = currentGeneration

    private val latestViewModel: AtomicReference<RaAchievementsWindowViewModel> =
        AtomicReference(RaAchievementsWindowViewModel.INITIAL)

    private val listeners: CopyOnWriteArrayList<(RaAchievementsWindowViewModel) -> Unit> = CopyOnWriteArrayList()

    val currentViewModel: RaAchievementsWindowViewModel get() = latestViewModel.get()

    fun addListener(listener: (RaAchievementsWindowViewModel) -> Unit): ListenerToken {
        listeners += listener
        return ListenerToken(listener)
    }

    fun removeListener(token: ListenerToken) {
        listeners.remove(token.listener)
    }

    fun bumpGeneration(): Long {
        currentGeneration += 1
        return currentGeneration
    }

    fun refresh() {
        val gen = currentGeneration
        val rom = loadedRomInfo()
        val state = signInState()
        val snapshot = runCatching { service.achievementListSnapshot() }.getOrNull()
        val stamped = snapshot?.copy(generation = gen)
        val viewModel = mapToViewModel(gen, rom, state, stamped)
        publish(viewModel)
    }

    private fun mapToViewModel(
        gen: Long,
        rom: LoadedRomSnapshot?,
        state: RaSignInState,
        snapshot: RaAchievementListSnapshot?,
    ): RaAchievementsWindowViewModel {
        return when {
            state is RaSignInState.Unavailable -> RaAchievementsWindowViewModel.Unavailable(
                generation = gen, reason = "RetroAchievements integration is not available on this build.",
            )

            state is RaSignInState.SignedOut -> RaAchievementsWindowViewModel.SignedOut(generation = gen)

            state is RaSignInState.Rejected -> RaAchievementsWindowViewModel.SignedOut(generation = gen)

            state is RaSignInState.Authenticating -> RaAchievementsWindowViewModel.SignedOut(generation = gen)

            state is RaSignInState.Offline -> RaAchievementsWindowViewModel.Offline(
                generation = gen, cause = state.cause,
            )

            rom == null -> RaAchievementsWindowViewModel.NoRom(generation = gen)

            snapshot == null -> RaAchievementsWindowViewModel.Unrecognized(
                generation = gen,
                displayName = rom.displayName,
                virtualFilename = rom.virtualFilename,
            )

            snapshot.totalCoreAchievements == 0 -> RaAchievementsWindowViewModel.NoCoreAchievements(
                generation = gen,
                gameTitle = snapshot.gameTitle,
                gameImageUrl = snapshot.gameImageUrl,
            )

            else -> RaAchievementsWindowViewModel.Recognized(
                generation = gen,
                snapshot = snapshot,
            )
        }
    }

    private fun publish(viewModel: RaAchievementsWindowViewModel) {
        if (viewModel.generation != currentGeneration) return
        latestViewModel.set(viewModel)
        for (l in listeners) {
            try {
                l(viewModel)
            } catch (e: Exception) {
                System.err.println("[RA] Achievements listener threw: ${e.javaClass.simpleName}")
            }
        }
    }

    fun clear() {
        publish(RaAchievementsWindowViewModel.NoRom(generation = currentGeneration))
    }

    data class ListenerToken internal constructor(internal val listener: (RaAchievementsWindowViewModel) -> Unit)
}
