package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Memory
import com.sun.jna.Pointer

internal class NativeRetroAchievementsService private constructor(
    private val bindings: RaFacadeBindings,
    private val handle: Pointer,
) : RetroAchievementsService {

    internal fun bridgeBindings(): RaFacadeBindings = bindings
    internal fun bridgeHandle(): Pointer = handle

    private val beforeShutdownHooks: MutableList<() -> Unit> = java.util.concurrent.CopyOnWriteArrayList()

    internal fun beforeShutdown(hook: () -> Unit) {
        beforeShutdownHooks += hook
    }

    val rcheevosVersion: String = bindings.ra_facade_rcheevos_version()
    val facadeVersion: String = bindings.ra_facade_version()

    private val prepareLock = Any()

    @Volatile
    private var lastConnectivityHealthy: Boolean = true
    @Volatile
    private var pendingSync: Boolean = false

    @Volatile
    internal var notificationListener: ((RaNotification) -> Unit)? = null

    @Volatile
    internal var achievementEventListener: ((RaAchievementEvent) -> Unit)? = null

    @Volatile
    internal var latencyTracker: RaLatencyTracker? = null

    override fun isSignedIn(): Boolean {
        return try {
            bindings.ra_facade_is_signed_in(handle) != 0
        } catch (e: UnsatisfiedLinkError) {
            false
        }
    }

    override fun prepareGame(sessionInfo: GameSessionInfo, timeoutMillis: Long): Boolean {
        synchronized(prepareLock) {
            val budgetMs = if (timeoutMillis > 0) timeoutMillis.toInt() else DEFAULT_PREPARE_TIMEOUT_MS
            val pollMs = DEFAULT_PREPARE_POLL_MS
            val rc = try {
                bindings.ra_facade_prepare_game(
                    handle,
                    sessionInfo.romBytes,
                    sessionInfo.romBytes.size,
                    sessionInfo.displayName,
                )
            } catch (e: UnsatisfiedLinkError) {
                return false
            }
            pendingSync = false
            if (rc != RaStatus.OK) return false
            val stateRef = com.sun.jna.ptr.IntByReference(0)
            val settleRc = try {
                bindings.ra_facade_wait_for_load_settle(handle, budgetMs, pollMs, stateRef)
            } catch (e: UnsatisfiedLinkError) {
                return false
            }
            return settleRc == RaStatus.OK && stateRef.value == RaLoadState.READY
        }
    }

    override fun gameSummary(): RaGameSummary? {
        val info = RaGameSummarySlot()
        try {
            info.write()
            val rc = bindings.ra_facade_get_game_summary(handle, info)
            if (rc != RaStatus.OK) return null
            info.read()
        } catch (e: UnsatisfiedLinkError) {
            return null
        }
        val progress = RaUserGameSummary()
        var unlocked = 0
        var pointsUnlocked = 0
        try {
            progress.write()
            val rc = bindings.ra_facade_get_user_game_summary(handle, progress)
            if (rc == RaStatus.OK) {
                progress.read()
                unlocked = progress.numUnlockedAchievements
                pointsUnlocked = progress.pointsUnlocked
            }
        } catch (e: UnsatisfiedLinkError) {
        }
        return RaGameSummary(
            gameId = info.id,
            title = bytesToString(info.title),
            hash = bytesToString(info.hash),
            badgeName = bytesToString(info.badgeName),
            imageUrl = bytesToString(info.imageUrl),
            numCoreAchievements = progress.numCoreAchievements,
            pointsCore = progress.pointsCore,
            numUnlockedAchievements = unlocked,
            pointsUnlocked = pointsUnlocked,
        )
    }

    override fun achievementListSnapshot(): RaAchievementListSnapshot? {
        try {
            val rc = bindings.ra_facade_create_achievement_list(
                handle,
                RaAchievementCategory.CORE,
                RaAchievementListGrouping.PROGRESS,
            )
            if (rc != RaStatus.OK) return null
        } catch (e: UnsatisfiedLinkError) {
            return null
        }

        try {
            val bucketCount = try {
                bindings.ra_facade_achievement_list_bucket_count(handle)
            } catch (e: UnsatisfiedLinkError) {
                return null
            }
            if (bucketCount <= 0) return null

            val summary = gameSummary()
            val gameTitle = summary?.title ?: ""
            val gameImageUrl = summary?.imageUrl ?: ""
            val totalCore = summary?.numCoreAchievements ?: 0
            val totalCorePoints = summary?.pointsCore ?: 0
            val unlockedCore = summary?.numUnlockedAchievements ?: 0
            val unlockedCorePoints = summary?.pointsUnlocked ?: 0

            val buckets = ArrayList<RaAchievementBucketSnapshot>(bucketCount)
            for (bIdx in 0 until bucketCount) {
                val bucketSlot = RaAchievementBucketSlot()
                val bucketRc = try {
                    bucketSlot.write()
                    val r = bindings.ra_facade_get_achievement_bucket(handle, bIdx, bucketSlot)
                    bucketSlot.read()
                    r
                } catch (e: UnsatisfiedLinkError) {
                    return null
                }
                if (bucketRc != RaStatus.OK) continue

                val bucketEnum = RaAchievementBucket.fromCode(bucketSlot.bucketType)
                val label = bytesToString(bucketSlot.label).ifEmpty { bucketEnum.label }
                val achievements = ArrayList<RaAchievement>(bucketSlot.achievementCount)

                for (aIdx in 0 until bucketSlot.achievementCount) {
                    val achSlot = RaAchievementSlot()
                    val achRc = try {
                        achSlot.write()
                        val r = bindings.ra_facade_get_achievement_at(handle, bIdx, aIdx, achSlot)
                        achSlot.read()
                        r
                    } catch (e: UnsatisfiedLinkError) {
                        return null
                    }
                    if (achRc != RaStatus.OK) continue
                    achievements += RaAchievement(
                        id = achSlot.id,
                        title = bytesToString(achSlot.title),
                        description = bytesToString(achSlot.description),
                        points = achSlot.points,
                        badgeName = bytesToString(achSlot.badgeName),
                        badgeUrlUnlocked = bytesToString(achSlot.badgeUrlUnlocked),
                        badgeUrlLocked = bytesToString(achSlot.badgeUrlLocked),
                        bucket = bucketEnum,
                        measuredProgress = bytesToString(achSlot.measuredProgress),
                        measuredPercent = achSlot.measuredPercent,
                        isUnlocked = achSlot.state == RaAchievementState.UNLOCKED,
                    )
                }

                buckets += RaAchievementBucketSnapshot(
                    bucket = bucketEnum,
                    label = label,
                    achievements = achievements,
                )
            }

            return RaAchievementListSnapshot(
                gameTitle = gameTitle,
                gameImageUrl = gameImageUrl,
                totalCoreAchievements = totalCore,
                totalCorePoints = totalCorePoints,
                unlockedCoreAchievements = unlockedCore,
                unlockedCorePoints = unlockedCorePoints,
                buckets = buckets,
                generation = 0L,
            )
        } finally {
            try { bindings.ra_facade_destroy_achievement_list(handle) } catch (_: UnsatisfiedLinkError) {}
        }
    }

    override fun evaluateFrame(frameIndex: Long) {
        val tracker = latencyTracker
        val startNanos = if (tracker != null) System.nanoTime() else 0L
        try {
            bindings.ra_facade_evaluate_frame(handle, frameIndex)
            bindings.ra_facade_idle(handle)
            drainEvents()
            if (pendingSync && lastConnectivityHealthy &&
                bindings.ra_facade_get_load_state(handle) == RaLoadState.READY) {
                pendingSync = false
            }
        } catch (e: UnsatisfiedLinkError) {
        } finally {
            if (tracker != null) {
                tracker.record(System.nanoTime() - startNanos)
            }
        }
    }

    override fun resetRuntime() {
        try {
            bindings.ra_facade_reset(handle)
        } catch (e: UnsatisfiedLinkError) {  }
    }

    override fun serializeProgress(): ByteArray? {
        val size = try {
            bindings.ra_facade_progress_size(handle)
        } catch (e: UnsatisfiedLinkError) {
            return null
        }
        if (size <= 0) return null
        val out = ByteArray(size)
        val written = try {
            bindings.ra_facade_serialize_progress(handle, out, size)
        } catch (e: UnsatisfiedLinkError) {
            return null
        }
        if (written <= 0) return null
        return if (written == out.size) out else out.copyOf(written)
    }

    override fun restoreProgress(progress: ByteArray?) {
        if (progress == null) {
            try { bindings.ra_facade_reset(handle) } catch (e: UnsatisfiedLinkError) {}
            return
        }
        try {
            bindings.ra_facade_restore_progress(handle, progress, progress.size)
        } catch (e: UnsatisfiedLinkError) {  }
    }

    override fun unloadGame() {
        pendingSync = false
        try {
            bindings.ra_facade_clear_events(handle)
            bindings.ra_facade_unload_game(handle)
        } catch (e: UnsatisfiedLinkError) {  }
    }

    private val isShutDown = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun shutdown() {
        if (!isShutDown.compareAndSet(false, true)) return
        for (hook in beforeShutdownHooks) {
            try {
                hook()
            } catch (e: Exception) {
                System.err.println("[RA] Shutdown hook threw: ${e.javaClass.simpleName}")
            }
        }
        beforeShutdownHooks.clear()
        notificationListener = null
        achievementEventListener = null
        latencyTracker = null
        try {
            bindings.ra_facade_destroy(handle)
        } catch (e: UnsatisfiedLinkError) {
        }
        activeReaderWrapper = null
    }


    fun isConnectivityHealthy(): Boolean = lastConnectivityHealthy

    fun isPendingSync(): Boolean = pendingSync


    private var activeReaderWrapper: RaReadMemoryFn? = null

    private val readerScratch: ByteArray = ByteArray(64)

    override fun installMemoryReader(reader: JvmReadMemoryFn) {
        try {
            val wrapper = wrapJvmReader(reader, readerScratch)
            activeReaderWrapper = wrapper
            bindings.ra_facade_set_memory_reader(handle, wrapper, handle)
        } catch (e: UnsatisfiedLinkError) {  }
    }

    private fun drainEvents() {
        val ev = RaEvent()
        while (true) {
            ev.write()
            val has = try {
                bindings.ra_facade_poll_event(handle, ev)
            } catch (e: UnsatisfiedLinkError) {
                return
            }
            if (has == 0) return
            ev.read()
            handleEvent(ev)
        }
    }

    private fun handleEvent(ev: RaEvent) {
        when (ev.type) {
            RaEventType.ACHIEVEMENT_TRIGGERED -> {
                val title = bytesToString(ev.achievementTitle)
                val description = bytesToString(ev.achievementDescription)
                val badgeName = bytesToString(ev.achievementBadge)
                System.err.println("[RA] Achievement unlocked: id=${ev.achievementId} points=${ev.achievementPoints} title=$title")
                val badgeUrl = if (badgeName.isEmpty()) "" else buildBadgeUrl(badgeName)
                val n = UnlockNotification(
                    achievementId = ev.achievementId,
                    title = title,
                    description = description,
                    points = ev.achievementPoints,
                    badgeUrl = badgeUrl,
                    displayUntilMillis = 0L,
                )
                pendingSync = true
                dispatchNotification(n)
                dispatchAchievementEvent(achievementEventListener, ev.achievementId)
            }
            RaEventType.ACHIEVEMENT_CHALLENGE_SHOW -> {
                dispatchAchievementEvent(achievementEventListener, ev.achievementId)
            }
            RaEventType.ACHIEVEMENT_CHALLENGE_HIDE -> {
                dispatchAchievementEvent(achievementEventListener, ev.achievementId)
            }
            RaEventType.ACHIEVEMENT_PROGRESS_SHOW -> {
                dispatchAchievementEvent(achievementEventListener, ev.achievementId)
            }
            RaEventType.ACHIEVEMENT_PROGRESS_HIDE -> {
                dispatchAchievementEvent(achievementEventListener, ev.achievementId)
            }
            RaEventType.ACHIEVEMENT_PROGRESS_UPDATE -> {
                dispatchAchievementEvent(achievementEventListener, ev.achievementId)
            }
            RaEventType.GAME_COMPLETED -> {
                System.err.println("[RA] Game completed (no mastery notification)")
            }
            RaEventType.SERVER_ERROR -> {
                System.err.println("[RA] Server error: code=${ev.serverResultCode} related_id=${ev.serverRelatedId}")
                dispatchNotification(SystemNotification(
                    severity = SystemSeverity.ERROR,
                    message = "RetroAchievements server error (code ${ev.serverResultCode})",
                    displayUntilMillis = 0L,
                ))
            }
            RaEventType.DISCONNECTED -> {
                System.err.println("[RA] Disconnected from server")
                lastConnectivityHealthy = false
                pendingSync = true
                dispatchNotification(SystemNotification(
                    severity = SystemSeverity.ERROR,
                    message = "RetroAchievements offline — unlocks will sync when reconnected",
                    displayUntilMillis = 0L,
                ))
            }
            RaEventType.RECONNECTED -> {
                System.err.println("[RA] Reconnected to server")
                lastConnectivityHealthy = true
                dispatchNotification(SystemNotification(
                    severity = SystemSeverity.INFO,
                    message = "Reconnected — syncing pending unlocks",
                    displayUntilMillis = 0L,
                ))
            }
            RaEventType.LEADERBOARD_SUBMITTED -> {
                dispatchNotification(SystemNotification(
                    severity = SystemSeverity.INFO,
                    message = "Leaderboard submission accepted",
                    displayUntilMillis = 0L,
                ))
            }
            RaEventType.LEADERBOARD_FAILED -> {
                dispatchNotification(SystemNotification(
                    severity = SystemSeverity.ERROR,
                    message = "Leaderboard submission failed (server error)",
                    displayUntilMillis = 0L,
                ))
            }
        }
    }

    private fun buildBadgeUrl(badgeName: String): String {
        val buf = ByteArray(RaGameSummarySlot.RA_FACADE_URL_MAX)
        return try {
            val rc = bindings.ra_facade_badge_url(badgeName, buf, buf.size)
            if (rc != RaStatus.OK) return ""
            val end = buf.indexOf(0)
            val trimmed = if (end >= 0) buf.copyOf(end) else buf
            String(trimmed, Charsets.UTF_8)
        } catch (e: UnsatisfiedLinkError) {
            ""
        }
    }

    private fun dispatchNotification(n: RaNotification) {
        val listener = notificationListener ?: return
        try {
            listener(n)
        } catch (e: Exception) {
            System.err.println("[RA] Notification listener threw: ${e.javaClass.simpleName}")
        }
    }

    private fun bytesToString(bytes: ByteArray): String {
        val end = bytes.indexOf(0)
        val trimmed = if (end >= 0) bytes.copyOf(end) else bytes
        return String(trimmed, Charsets.UTF_8)
    }

    companion object {
        @JvmStatic
        fun load(): NativeRetroAchievementsService? {
            val bindings = RaFacadeBindings.load() ?: run {
                System.err.println("[RA] Native library unavailable — using NoOp service")
                return null
            }
            val handle = try {
                bindings.ra_facade_create(SERVER_URL, USER_AGENT)
            } catch (e: UnsatisfiedLinkError) {
                System.err.println("[RA] Native library failed to initialise — using NoOp service")
                return null
            }
            if (handle == null) {
                System.err.println("[RA] rcheevos client creation returned null — using NoOp service")
                return null
            }
            return NativeRetroAchievementsService(bindings, handle)
        }

        private val SERVER_URL: String? = null

        private const val USER_AGENT = "Nestlin/1.0"

        const val DEFAULT_PREPARE_TIMEOUT_MS: Int = 10_000

        const val DEFAULT_PREPARE_POLL_MS: Int = 50

    }
}

internal fun peekReader(memory: Memory): JvmReadMemoryFn =
    JvmReadMemoryFn { address, buffer, numBytes ->
        if (address < 0 || address > 0xFFFF) return@JvmReadMemoryFn 0
        if (numBytes <= 0) return@JvmReadMemoryFn 0
        val n = numBytes.coerceAtMost(buffer.size)
        if (n <= 0) return@JvmReadMemoryFn 0
        for (i in 0 until n) {
            buffer[i] = memory.peek(address + i)
        }
        n
    }

internal fun dispatchAchievementEvent(
    listener: ((RaAchievementEvent) -> Unit)?,
    achievementId: Int,
) {
    if (listener == null) return
    try {
        listener(RaAchievementEvent(achievementId))
    } catch (e: Exception) {
        System.err.println("[RA] Achievement event listener threw: ${e.javaClass.simpleName}: ${e.message}")
        e.printStackTrace()
    }
}
