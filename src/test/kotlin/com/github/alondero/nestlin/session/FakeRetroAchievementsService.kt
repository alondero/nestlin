package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.testutil.failTest

class FakeRetroAchievementsService(
    @Volatile var prepareGameResult: Boolean = true,
    @Volatile var prepareGameException: Throwable? = null,
    @Volatile var gameSummaryResult: RaGameSummary? = null,
    @Volatile var achievementListResult: RaAchievementListSnapshot? = null,
) : RetroAchievementsService {

    val calls: MutableList<Call> = mutableListOf()

    var lastPreparedInfo: GameSessionInfo? = null
        private set

    var lastRestoredProgress: ByteArray? = null
        private set

    var lastPrepareTimeoutMs: Long = 0L
        private set

    sealed interface Call {
        data class PrepareGame(val info: GameSessionInfo, val timeoutMs: Long) : Call
        data class PrepareGameFailed(val info: GameSessionInfo, val timeoutMs: Long) : Call
        data class EvaluateFrame(val frameIndex: Long) : Call
        object InstallMemoryReader : Call
        object ResetRuntime : Call
        data class SerializeProgress(val token: Int) : Call
        data class RestoreProgress(val progress: ByteArray?) : Call
        object UnloadGame : Call
        object Shutdown : Call
        object GameSummary : Call
        object AchievementListSnapshot : Call
    }

    override fun isSignedIn(): Boolean = true

    override fun prepareGame(sessionInfo: GameSessionInfo, timeoutMillis: Long): Boolean {
        lastPreparedInfo = sessionInfo
        lastPrepareTimeoutMs = timeoutMillis
        val ex = prepareGameException
        return if (ex != null) {
            calls += Call.PrepareGameFailed(sessionInfo, timeoutMillis)
            throw ex
        } else {
            calls += Call.PrepareGame(sessionInfo, timeoutMillis)
            prepareGameResult
        }
    }

    override fun installMemoryReader(reader: JvmReadMemoryFn) {
        calls += Call.InstallMemoryReader
    }

    override fun resetRuntime() {
        calls += Call.ResetRuntime
    }

    override fun evaluateFrame(frameIndex: Long) {
        calls += Call.EvaluateFrame(frameIndex)
    }

    override fun serializeProgress(): ByteArray? {
        val token = calls.size
        calls += Call.SerializeProgress(token)
        return byteArrayOf(0x52, 0x41, token.toByte())
    }

    override fun restoreProgress(progress: ByteArray?) {
        lastRestoredProgress = progress
        calls += Call.RestoreProgress(progress?.copyOf())
    }

    override fun unloadGame() {
        calls += Call.UnloadGame
    }

    override fun shutdown() {
        calls += Call.Shutdown
    }

    override fun gameSummary(): RaGameSummary? {
        calls += Call.GameSummary
        return gameSummaryResult
    }

    override fun achievementListSnapshot(): RaAchievementListSnapshot? {
        calls += Call.AchievementListSnapshot
        return achievementListResult
    }

    fun assertCallsInOrder(vararg expected: Call): Int {
        var idx = 0
        for (needle in expected) {
            val found = calls.drop(idx).indexOfFirst { it.matches(needle) }
            if (found < 0) {
                failTest(
                    "Expected $needle at position >= $idx in call log; saw:\n  " +
                        calls.withIndex().joinToString("\n  ") { (i, c) -> "$i: $c" }
                )
            }
            idx += found + 1
        }
        return idx - 1
    }

    fun assertCallAt(index: Int, needle: Call) {
        if (index < 0 || index >= calls.size) {
            failTest(
                "Call index $index out of range; log has ${calls.size} entries:\n  " +
                    calls.withIndex().joinToString("\n  ") { (i, c) -> "$i: $c" }
            )
        }
        if (!calls[index].matches(needle)) {
            failTest(
                "Call at $index was ${calls[index]}, expected $needle. Full log:\n  " +
                    calls.withIndex().joinToString("\n  ") { (i, c) -> "$i: $c" }
            )
        }
    }

    private fun Call.matches(other: Call): Boolean = when (this) {
        is Call.PrepareGame -> other is Call.PrepareGame &&
            info == other.info && timeoutMs == other.timeoutMs
        is Call.PrepareGameFailed -> other is Call.PrepareGameFailed &&
            info == other.info && timeoutMs == other.timeoutMs
        is Call.EvaluateFrame -> other is Call.EvaluateFrame && frameIndex == other.frameIndex
        Call.InstallMemoryReader -> other is Call.InstallMemoryReader
        Call.ResetRuntime -> other is Call.ResetRuntime
        is Call.SerializeProgress -> other is Call.SerializeProgress
        is Call.RestoreProgress -> other is Call.RestoreProgress &&
            (progress?.contentEquals(other.progress) ?: (other.progress == null))
        Call.UnloadGame -> other is Call.UnloadGame
        Call.Shutdown -> other is Call.Shutdown
        Call.GameSummary -> other is Call.GameSummary
        Call.AchievementListSnapshot -> other is Call.AchievementListSnapshot
    }

    @Suppress("unused")
    private fun demoInfo(): GameSessionInfo = GameSessionInfo(
        displayName = "demo",
        virtualFilename = "demo.nes",
        sourcePath = null,
        romBytes = byteArrayOf(0x4E, 0x45, 0x53, 0x1A, 1, 0),
        nesHash = null,
        region = Region.NTSC,
    )
}
