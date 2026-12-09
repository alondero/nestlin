package com.github.alondero.nestlin.session

object NoOpRetroAchievementsService : RetroAchievementsService {
    override fun isSignedIn(): Boolean = false
    override fun prepareGame(sessionInfo: GameSessionInfo, timeoutMillis: Long): Boolean = false
    override fun evaluateFrame(frameIndex: Long) = Unit
    override fun installMemoryReader(reader: JvmReadMemoryFn) = Unit
    override fun resetRuntime() = Unit
    override fun serializeProgress(): ByteArray? = null
    override fun restoreProgress(progress: ByteArray?) = Unit
    override fun unloadGame() = Unit
    override fun shutdown() = Unit
    override fun gameSummary(): RaGameSummary? = null
    override fun achievementListSnapshot(): RaAchievementListSnapshot? = null
}
