package com.github.alondero.nestlin.session

data class RaGameSummary(
    val gameId: Int,
    val title: String,
    val hash: String,
    val badgeName: String,
    val imageUrl: String,
    val numCoreAchievements: Int,
    val pointsCore: Int,
    val numUnlockedAchievements: Int,
    val pointsUnlocked: Int,
) {
    val hasCoreAchievements: Boolean get() = numCoreAchievements > 0

    val isRecognized: Boolean get() = gameId > 0 && hash.isNotEmpty()
}
