package com.github.alondero.nestlin.session

data class RaAchievement(
    val id: Int,
    val title: String,
    val description: String,
    val points: Int,
    val badgeName: String,
    val badgeUrlUnlocked: String,
    val badgeUrlLocked: String,
    val bucket: RaAchievementBucket,
    val measuredProgress: String,
    val measuredPercent: Float,
    val isUnlocked: Boolean,
)

enum class RaAchievementBucket(val label: String) {
    UNKNOWN("Unknown"),
    LOCKED("Locked"),
    UNLOCKED("Unlocked"),
    UNSUPPORTED("Unsupported"),
    UNOFFICIAL("Unofficial"),
    RECENTLY_UNLOCKED("Recently Unlocked"),
    ACTIVE_CHALLENGE("Active Challenges"),
    ALMOST_THERE("Almost There"),
    UNSYNCED("Unsynced");

    companion object {
        fun fromCode(code: Int): RaAchievementBucket = when (code) {
            1 -> LOCKED
            2 -> UNLOCKED
            3 -> UNSUPPORTED
            4 -> UNOFFICIAL
            5 -> RECENTLY_UNLOCKED
            6 -> ACTIVE_CHALLENGE
            7 -> ALMOST_THERE
            8 -> UNSYNCED
            else -> UNKNOWN
        }
    }
}

data class RaAchievementBucketSnapshot(
    val bucket: RaAchievementBucket,
    val label: String,
    val achievements: List<RaAchievement>,
)

data class RaAchievementListSnapshot(
    val gameTitle: String,
    val gameImageUrl: String,
    val totalCoreAchievements: Int,
    val totalCorePoints: Int,
    val unlockedCoreAchievements: Int,
    val unlockedCorePoints: Int,
    val buckets: List<RaAchievementBucketSnapshot>,
    val generation: Long,
)
