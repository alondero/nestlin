package com.github.alondero.nestlin.session

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference

internal interface RaFacadeBindings : Library {

    fun ra_facade_poll_event(handle: Pointer, out: RaEvent): Int

    fun ra_facade_clear_events(handle: Pointer)


    fun ra_facade_has_achievements(handle: Pointer): Int

    fun ra_facade_create_achievement_list(handle: Pointer, category: Int, grouping: Int): Int

    fun ra_facade_achievement_list_bucket_count(handle: Pointer): Int

    fun ra_facade_get_achievement_bucket(handle: Pointer, bucketIndex: Int, out: RaAchievementBucketSlot): Int

    fun ra_facade_get_achievement_at(handle: Pointer, bucketIndex: Int, achievementIndex: Int, out: RaAchievementSlot): Int

    fun ra_facade_destroy_achievement_list(handle: Pointer)

    fun ra_facade_create(serverUrl: String?, userAgent: String?): Pointer?

    fun ra_facade_destroy(handle: Pointer?): Int

    fun ra_facade_is_signed_in(handle: Pointer): Int

    fun ra_facade_begin_login_with_password(handle: Pointer, username: String, password: String): Int

    fun ra_facade_begin_login_with_token(handle: Pointer, username: String, token: String): Int

    fun ra_facade_logout(handle: Pointer)

    fun ra_facade_get_user_info(handle: Pointer, out: RaUserInfo): Int

    fun ra_facade_take_login_result(handle: Pointer, outResult: IntByReference, outMessage: ByteArray, messageCapacity: Int): Int

    fun ra_facade_dequeue_http_request(handle: Pointer, out: RaHttpRequestSlot): Int

    fun ra_facade_complete_http_request(handle: Pointer, requestId: Int, status: Int, body: ByteArray?, bodyLength: Int): Int

    fun ra_facade_prepare_game(handle: Pointer, romBytes: ByteArray, romLen: Int, displayName: String?): Int

    fun ra_facade_hash_nes_rom(romBytes: ByteArray, romLen: Int, outHash: ByteArray): Int

    fun ra_facade_get_user_game_summary(handle: Pointer, out: RaUserGameSummary): Int

    fun ra_facade_get_game_summary(handle: Pointer, out: RaGameSummarySlot): Int

    fun ra_facade_wait_for_load_settle(handle: Pointer, timeoutMs: Int, pollMs: Int, outState: IntByReference): Int

    fun ra_facade_badge_url(badgeName: String, outUrl: ByteArray, outUrlCapacity: Int): Int

    fun ra_facade_evaluate_frame(handle: Pointer, frameIndex: Long)

    fun ra_facade_idle(handle: Pointer)

    fun ra_facade_reset(handle: Pointer)

    fun ra_facade_unload_game(handle: Pointer)

    fun ra_facade_get_load_state(handle: Pointer): Int

    fun ra_facade_get_game_info(handle: Pointer, out: RaGameInfo): Int

    fun ra_facade_set_memory_reader(handle: Pointer, fn: RaReadMemoryFn?, userdata: Pointer?): Int

    fun ra_facade_progress_size(handle: Pointer): Int

    fun ra_facade_serialize_progress(handle: Pointer, out: ByteArray, outCapacity: Int): Int

    fun ra_facade_restore_progress(handle: Pointer, data: ByteArray?, dataLen: Int): Int

    fun ra_facade_rcheevos_version(): String

    fun ra_facade_version(): String

    companion object {
        fun load(): RaFacadeBindings? {
            val preflight = RaManifest.loadForCurrentPlatform()
            if (preflight is RaManifest.LoadResult.Failure) {
                logFailure(preflight)
                return null
            }
            val success = preflight as RaManifest.LoadResult.Success

            val extracted = try {
                writeLibraryToTemp(success.entry, success.libraryBytes)
            } catch (e: Throwable) {
                return logFailureAndReturnNull(
                    RaManifest.LoadResult.Failure(
                        reason = RaManifest.LoadResult.Reason.NATIVE_LOAD_FAILED,
                        message = "Failed to extract ${success.entry.libraryFilename} " +
                            "from JAR resource ${success.entry.resourcePath} on " +
                            "${success.entry.platformId}: ${e.javaClass.simpleName}: ${e.message}",
                    )
                )
            }
            if (extracted == null) {
                return logFailureAndReturnNull(
                    RaManifest.LoadResult.Failure(
                        reason = RaManifest.LoadResult.Reason.LIBRARY_MISSING,
                        message = "Bundled library missing for ${success.entry.platformId} " +
                            "(expected at ${success.entry.resourcePath}).",
                    )
                )
            }

            val lib: RaFacadeBindings = try {
                Native.load(extracted.absolutePath, RaFacadeBindings::class.java)
                    ?: return logFailureAndReturnNull(
                        RaManifest.LoadResult.Failure(
                            reason = RaManifest.LoadResult.Reason.NATIVE_LOAD_FAILED,
                            message = "JNA returned null binding for rcheevos_facade on ${success.entry.platformId}.",
                        )
                    )
            } catch (e: UnsatisfiedLinkError) {
                return logFailureAndReturnNull(
                    RaManifest.LoadResult.Failure(
                        reason = RaManifest.LoadResult.Reason.NATIVE_LOAD_FAILED,
                        message = "UnsatisfiedLinkError loading rcheevos_facade on ${success.entry.platformId}: ${e.message}",
                    )
                )
            } catch (e: ExceptionInInitializerError) {
                return logFailureAndReturnNull(
                    RaManifest.LoadResult.Failure(
                        reason = RaManifest.LoadResult.Reason.NATIVE_LOAD_FAILED,
                        message = "Native library static initializer failed on ${success.entry.platformId}: " +
                            "${e.exception?.javaClass?.simpleName}: ${e.exception?.message}",
                    )
                )
            } catch (e: Throwable) {
                return logFailureAndReturnNull(
                    RaManifest.LoadResult.Failure(
                        reason = RaManifest.LoadResult.Reason.NATIVE_LOAD_FAILED,
                        message = "Unexpected load failure on ${success.entry.platformId}: " +
                            "${e.javaClass.simpleName}: ${e.message}",
                    )
                )
            }

            val manifest = RaManifest.loadManifest()
            val expectedRcheevosVersion = manifest?.rcheevosVersion
            val expectedFacadeVersion = manifest?.facadeVersion
            val actualRcheevosVersion = try { lib.ra_facade_rcheevos_version() } catch (e: Throwable) { null }
            val actualFacadeVersion = try { lib.ra_facade_version() } catch (e: Throwable) { null }

            if (expectedRcheevosVersion != null && actualRcheevosVersion != null &&
                actualRcheevosVersion != expectedRcheevosVersion) {
                return logFailureAndReturnNull(
                    RaManifest.LoadResult.Failure(
                        reason = RaManifest.LoadResult.Reason.RCHEEVOS_VERSION_MISMATCH,
                        message = "rcheevos version mismatch: expected $expectedRcheevosVersion, " +
                            "library reports $actualRcheevosVersion.",
                    )
                )
            }
            if (expectedFacadeVersion != null && actualFacadeVersion != null &&
                actualFacadeVersion != expectedFacadeVersion) {
                return logFailureAndReturnNull(
                    RaManifest.LoadResult.Failure(
                        reason = RaManifest.LoadResult.Reason.FACADE_VERSION_MISMATCH,
                        message = "Façade version mismatch: expected $expectedFacadeVersion, " +
                            "library reports $actualFacadeVersion.",
                    )
                )
            }

            return lib
        }

        private fun writeLibraryToTemp(entry: RaManifest.Entry, bytes: ByteArray): java.io.File? {
            if (bytes.isEmpty()) return null
            val suffix = when {
                entry.libraryFilename.endsWith(".dll") -> ".dll"
                entry.libraryFilename.endsWith(".dylib") -> ".dylib"
                entry.libraryFilename.endsWith(".so") -> ".so"
                else -> ""
            }
            val tempDir = java.nio.file.Files.createTempDirectory("nestlin-ra-").toFile()
            tempDir.deleteOnExit()
            val tempFile = java.io.File(tempDir, entry.libraryFilename.removeSuffix(suffix) + suffix)
            tempFile.deleteOnExit()
            tempFile.writeBytes(bytes)
            return tempFile
        }

        private fun logFailure(failure: RaManifest.LoadResult.Failure) {
            System.err.println("[RA] Native library unavailable — ${failure.reason}: ${failure.message}")
        }

        private fun logFailureAndReturnNull(failure: RaManifest.LoadResult.Failure): RaFacadeBindings? {
            logFailure(failure)
            return null
        }
    }
}

fun interface JvmReadMemoryFn {
    fun read(address: Int, buffer: ByteArray, numBytes: Int): Int
}

fun interface RaReadMemoryFn : com.sun.jna.Callback {
    fun read(address: Int, buffer: Pointer, numBytes: Int, userdata: Pointer?): Int
}

internal fun wrapJvmReader(jvm: JvmReadMemoryFn, scratch: ByteArray): RaReadMemoryFn =
    RaReadMemoryFn { address, buffer, numBytes, _ ->
        if (numBytes <= 0) return@RaReadMemoryFn 0
        val tmp: ByteArray = if (numBytes <= scratch.size) scratch else ByteArray(numBytes)
        val written = jvm.read(address, tmp, numBytes).coerceIn(0, numBytes)
        if (written > 0) {
            buffer.write(0, tmp, 0, written)
        }
        written
    }

internal class RaEvent : Structure() {

    @JvmField var type: Int = 0

    @JvmField var achievementId: Int = 0
    @JvmField var achievementPoints: Int = 0
    @JvmField var achievementTitle: ByteArray = ByteArray(RA_FACADE_TITLE_MAX)
    @JvmField var achievementDescription: ByteArray = ByteArray(RA_FACADE_DESCRIPTION_MAX)
    @JvmField var achievementBadge: ByteArray = ByteArray(RA_FACADE_BADGE_MAX)

    @JvmField var leaderboardId: Int = 0
    @JvmField var leaderboardFormat: Int = 0
    @JvmField var leaderboardTracker: ByteArray = ByteArray(RA_FACADE_TRACKER_MAX)
    @JvmField var leaderboardLowerIsBetter: Int = 0

    @JvmField var measuredPercent: Float = 0f

    @JvmField var serverResultCode: Int = 0
    @JvmField var serverErrorMessage: ByteArray = ByteArray(RA_FACADE_ERROR_MAX)
    @JvmField var serverApiPath: ByteArray = ByteArray(RA_FACADE_API_MAX)
    @JvmField var serverRelatedId: Int = 0

    override fun getFieldOrder(): List<String> = listOf(
        "type",
        "achievementId", "achievementPoints", "achievementTitle", "achievementDescription", "achievementBadge",
        "leaderboardId", "leaderboardFormat", "leaderboardTracker", "leaderboardLowerIsBetter",
        "measuredPercent",
        "serverResultCode", "serverErrorMessage", "serverApiPath", "serverRelatedId",
    )

    companion object {
        const val RA_FACADE_TITLE_MAX = 128
        const val RA_FACADE_DESCRIPTION_MAX = 256
        const val RA_FACADE_BADGE_MAX = 16
        const val RA_FACADE_TRACKER_MAX = 64
        const val RA_FACADE_ERROR_MAX = 256
        const val RA_FACADE_API_MAX = 128
    }
}

internal class RaGameInfo : Structure() {
    @JvmField var state: Int = 0
    @JvmField var gameId: Int = 0
    @JvmField var hasAchievements: Int = 0
    @JvmField var hasLeaderboards: Int = 0
    @JvmField var hardcoreEnabled: Int = 0
    override fun getFieldOrder(): List<String> = listOf(
        "state", "gameId", "hasAchievements", "hasLeaderboards", "hardcoreEnabled",
    )
}

internal class RaUserGameSummary : Structure() {
    @JvmField var numCoreAchievements: Int = 0
    @JvmField var numUnofficialAchievements: Int = 0
    @JvmField var numUnlockedAchievements: Int = 0
    @JvmField var numUnsupportedAchievements: Int = 0
    @JvmField var pointsCore: Int = 0
    @JvmField var pointsUnlocked: Int = 0
    override fun getFieldOrder(): List<String> = listOf(
        "numCoreAchievements",
        "numUnofficialAchievements",
        "numUnlockedAchievements",
        "numUnsupportedAchievements",
        "pointsCore",
        "pointsUnlocked",
    )
}

internal class RaGameSummarySlot : Structure() {
    @JvmField var id: Int = 0
    @JvmField var title: ByteArray = ByteArray(RA_FACADE_TITLE_BUF_MAX)
    @JvmField var hash: ByteArray = ByteArray(RA_FACADE_HASH_LEN)
    @JvmField var badgeName: ByteArray = ByteArray(RA_FACADE_BADGE_NAME_MAX)
    @JvmField var imageUrl: ByteArray = ByteArray(RA_FACADE_URL_MAX)
    override fun getFieldOrder(): List<String> = listOf(
        "id", "title", "hash", "badgeName", "imageUrl",
    )

    companion object {
        const val RA_FACADE_HASH_LEN = 33
        const val RA_FACADE_TITLE_BUF_MAX = 256
        const val RA_FACADE_URL_MAX = 512
        const val RA_FACADE_BADGE_NAME_MAX = 16
    }
}

internal class RaUserInfo : Structure() {
    @JvmField var username: ByteArray = ByteArray(RA_FACADE_USERNAME_MAX)
    @JvmField var displayName: ByteArray = ByteArray(RA_FACADE_DISPLAY_NAME_MAX)
    @JvmField var avatarUrl: ByteArray = ByteArray(RA_FACADE_AVATAR_URL_MAX)
    @JvmField var token: ByteArray = ByteArray(RA_FACADE_TOKEN_MAX)
    @JvmField var score: Int = 0
    @JvmField var scoreSoftcore: Int = 0
    @JvmField var numUnreadMessages: Int = 0
    override fun getFieldOrder(): List<String> = listOf(
        "username", "displayName", "avatarUrl", "token",
        "score", "scoreSoftcore", "numUnreadMessages",
    )

    companion object {
        const val RA_FACADE_USERNAME_MAX = 128
        const val RA_FACADE_DISPLAY_NAME_MAX = 128
        const val RA_FACADE_AVATAR_URL_MAX = 256
        const val RA_FACADE_TOKEN_MAX = 64
    }
}

internal class RaHttpRequestSlot : Structure() {
    @JvmField var requestId: Int = 0
    @JvmField var url: ByteArray = ByteArray(RA_FACADE_HTTP_URL_MAX)
    @JvmField var postData: ByteArray = ByteArray(RA_FACADE_HTTP_BODY_MAX)
    @JvmField var contentType: ByteArray = ByteArray(RA_FACADE_HTTP_CONTENT_TYPE_MAX)
    @JvmField var hasPostData: Byte = 0
    @JvmField var reserved: ByteArray = ByteArray(3)
    override fun getFieldOrder(): List<String> = listOf(
        "requestId", "url", "postData", "contentType", "hasPostData", "reserved",
    )

    companion object {
        const val RA_FACADE_HTTP_URL_MAX = 512
        const val RA_FACADE_HTTP_BODY_MAX = 4096
        const val RA_FACADE_HTTP_CONTENT_TYPE_MAX = 64
    }
}


internal object RaStatus {
    const val OK = 0
    const val ERR_NULL_HANDLE = -1
    const val ERR_INVALID_ARG = -2
    const val ERR_BUFFER_TOO_SMALL = -3
    const val ERR_NO_GAME = -4
    const val ERR_LIBRARY_STATE = -5
    const val ERR_NOT_SIGNED_IN = -6
    const val ERR_INTERNAL = -7
    const val ERR_DESTROYED = -8
}

internal object RaLoginOutcome {
    const val NONE = 0
    const val SUCCEEDED = 1
    const val FAILED = 2
}

internal object RcResult {
    const val ABORTED = -31
    const val NO_RESPONSE = -32
    const val ACCESS_DENIED = -33
    const val INVALID_CREDENTIALS = -34
    const val EXPIRED_TOKEN = -35
}

internal object RaLoadState {
    const val IDLE = 0
    const val AWAITING_LOGIN = 1
    const val IDENTIFYING = 2
    const val STARTING = 3
    const val READY = 4
    const val FAILED = 5
    const val ABORTED = 6
}

internal object RaEventType {
    const val NONE = 0
    const val ACHIEVEMENT_TRIGGERED = 1
    const val ACHIEVEMENT_CHALLENGE_SHOW = 2
    const val ACHIEVEMENT_CHALLENGE_HIDE = 3
    const val ACHIEVEMENT_PROGRESS_SHOW = 4
    const val ACHIEVEMENT_PROGRESS_HIDE = 5
    const val ACHIEVEMENT_PROGRESS_UPDATE = 6
    const val LEADERBOARD_STARTED = 7
    const val LEADERBOARD_FAILED = 8
    const val LEADERBOARD_SUBMITTED = 9
    const val LEADERBOARD_TRACKER_SHOW = 10
    const val LEADERBOARD_TRACKER_HIDE = 11
    const val LEADERBOARD_TRACKER_UPDATE = 12
    const val LEADERBOARD_SCOREBOARD = 13
    const val GAME_COMPLETED = 14
    const val RESET = 15
    const val SERVER_ERROR = 16
    const val DISCONNECTED = 17
    const val RECONNECTED = 18
}


internal class RaAchievementSlot : Structure() {
    @JvmField var id: Int = 0
    @JvmField var points: Int = 0
    @JvmField var state: Int = 0
    @JvmField var category: Int = 0
    @JvmField var bucket: Int = 0
    @JvmField var measuredPercent: Float = 0f
    @JvmField var title: ByteArray = ByteArray(RA_FACADE_ACH_TITLE_MAX)
    @JvmField var description: ByteArray = ByteArray(RA_FACADE_ACH_DESCRIPTION_MAX)
    @JvmField var badgeName: ByteArray = ByteArray(RA_FACADE_ACH_BADGE_NAME_MAX)
    @JvmField var badgeUrlUnlocked: ByteArray = ByteArray(RA_FACADE_ACH_URL_MAX)
    @JvmField var badgeUrlLocked: ByteArray = ByteArray(RA_FACADE_ACH_URL_MAX)
    @JvmField var measuredProgress: ByteArray = ByteArray(RA_FACADE_ACH_MEASURED_MAX)
    override fun getFieldOrder(): List<String> = listOf(
        "id", "points", "state", "category", "bucket", "measuredPercent",
        "title", "description", "badgeName", "badgeUrlUnlocked", "badgeUrlLocked",
        "measuredProgress",
    )

    companion object {
        const val RA_FACADE_ACH_TITLE_MAX = 128
        const val RA_FACADE_ACH_DESCRIPTION_MAX = 256
        const val RA_FACADE_ACH_BADGE_NAME_MAX = 16
        const val RA_FACADE_ACH_URL_MAX = 512
        const val RA_FACADE_ACH_MEASURED_MAX = 32
    }
}

internal class RaAchievementBucketSlot : Structure() {
    @JvmField var bucketType: Int = 0
    @JvmField var subsetId: Int = 0
    @JvmField var achievementCount: Int = 0
    @JvmField var label: ByteArray = ByteArray(RA_FACADE_BUCKET_LABEL_MAX)
    override fun getFieldOrder(): List<String> = listOf(
        "bucketType", "subsetId", "achievementCount", "label",
    )

    companion object {
        const val RA_FACADE_BUCKET_LABEL_MAX = 64
    }
}

internal object RaAchievementCategory {
    const val CORE = 1
    const val UNOFFICIAL = 2
    const val CORE_AND_UNOFFICIAL = 3
}

internal object RaAchievementListGrouping {
    const val LOCK_STATE = 0
    const val PROGRESS = 1
}

internal object RaAchievementState {
    const val INACTIVE = 0
    const val ACTIVE = 1
    const val UNLOCKED = 2
    const val DISABLED = 3
}
