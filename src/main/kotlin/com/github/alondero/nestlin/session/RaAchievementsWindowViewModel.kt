package com.github.alondero.nestlin.session

sealed interface RaAchievementsWindowViewModel {
    val generation: Long

    data class Unavailable(
        override val generation: Long,
        val reason: String,
    ) : RaAchievementsWindowViewModel

    data class SignedOut(override val generation: Long) : RaAchievementsWindowViewModel

    data class Offline(override val generation: Long, val cause: String) : RaAchievementsWindowViewModel

    data class NoRom(override val generation: Long) : RaAchievementsWindowViewModel

    data class Unrecognized(
        override val generation: Long,
        val displayName: String,
        val virtualFilename: String,
    ) : RaAchievementsWindowViewModel

    data class NoCoreAchievements(
        override val generation: Long,
        val gameTitle: String,
        val gameImageUrl: String,
    ) : RaAchievementsWindowViewModel

    data class Recognized(
        override val generation: Long,
        val snapshot: RaAchievementListSnapshot,
    ) : RaAchievementsWindowViewModel

    companion object {
        val INITIAL: RaAchievementsWindowViewModel = Unavailable(generation = 0L, reason = "RetroAchievements is starting…")
    }
}
