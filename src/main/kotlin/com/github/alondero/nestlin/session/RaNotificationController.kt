package com.github.alondero.nestlin.session

import java.util.ArrayDeque

class RaNotificationController(
    val unlockDurationMillis: Long = DEFAULT_UNLOCK_DURATION_MS,
    val systemInfoDurationMillis: Long = DEFAULT_SYSTEM_INFO_MS,
    val systemErrorDurationMillis: Long = DEFAULT_SYSTEM_ERROR_MS,
) {

    private val lock = Any()

    private val unlocks: ArrayDeque<UnlockNotification> = ArrayDeque()
    private var system: SystemNotification? = null
    private var systemPublishedAtMillis: Long = 0L

    val hasPending: Boolean
        get() = synchronized(lock) { unlocks.isNotEmpty() || system != null }

    val pendingUnlocks: List<UnlockNotification>
        get() = synchronized(lock) { unlocks.toList() }

    val currentSystem: SystemNotification?
        get() = synchronized(lock) { system }

    fun publishUnlock(
        achievementId: Int,
        title: String,
        description: String,
        points: Int,
        badgeUrl: String,
        nowMillis: Long,
    ): UnlockNotification = synchronized(lock) {
        val newExpiry = if (unlocks.isEmpty()) {
            nowMillis + unlockDurationMillis
        } else {
            unlocks.peekLast().displayUntilMillis + unlockDurationMillis
        }
        val n = UnlockNotification(
            achievementId = achievementId,
            title = title,
            description = description,
            points = points,
            badgeUrl = badgeUrl,
            displayUntilMillis = newExpiry,
        )
        unlocks.addLast(n)
        n
    }

    fun publishSystem(
        severity: SystemSeverity,
        message: String,
        nowMillis: Long,
    ): SystemNotification = synchronized(lock) {
        val duration = when (severity) {
            SystemSeverity.INFO -> systemInfoDurationMillis
            SystemSeverity.ERROR -> systemErrorDurationMillis
        }
        val n = SystemNotification(
            severity = severity,
            message = message,
            displayUntilMillis = nowMillis + duration,
        )
        system = n
        systemPublishedAtMillis = nowMillis
        n
    }

    fun visibleAt(nowMillis: Long): RaNotification? = synchronized(lock) {
        val s = system
        if (s != null) {
            if (nowMillis < systemPublishedAtMillis) {
            } else if (nowMillis >= s.displayUntilMillis) {
                system = null
            } else {
                return@synchronized s
            }
        }
        while (unlocks.isNotEmpty()) {
            val head = unlocks.peekFirst()!!
            if (nowMillis >= head.displayUntilMillis) {
                unlocks.pollFirst()
            } else {
                return@synchronized head
            }
        }
        null
    }

    fun markRomChange() = synchronized(lock) {
        unlocks.clear()
        system = null
        systemPublishedAtMillis = 0L
    }

    fun clearSystem() = synchronized(lock) {
        system = null
        systemPublishedAtMillis = 0L
    }

    fun clearUnlocks() = synchronized(lock) {
        unlocks.clear()
    }

    companion object {
        const val DEFAULT_UNLOCK_DURATION_MS: Long = 5_000L

        const val DEFAULT_SYSTEM_INFO_MS: Long = 2_500L

        const val DEFAULT_SYSTEM_ERROR_MS: Long = 4_000L
    }
}

sealed interface RaNotification {
    val displayUntilMillis: Long
}

data class UnlockNotification(
    val achievementId: Int,
    val title: String,
    val description: String,
    val points: Int,
    val badgeUrl: String,
    override val displayUntilMillis: Long,
) : RaNotification

data class SystemNotification(
    val severity: SystemSeverity,
    val message: String,
    override val displayUntilMillis: Long,
) : RaNotification

enum class SystemSeverity { INFO, ERROR }