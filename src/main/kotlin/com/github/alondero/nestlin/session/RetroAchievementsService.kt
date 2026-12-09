package com.github.alondero.nestlin.session

interface RetroAchievementsService {

    fun isSignedIn(): Boolean

    fun prepareGame(sessionInfo: GameSessionInfo, timeoutMillis: Long): Boolean

    fun evaluateFrame(frameIndex: Long)

    fun installMemoryReader(reader: JvmReadMemoryFn) {  }

    fun resetRuntime()

    fun serializeProgress(): ByteArray?

    fun restoreProgress(progress: ByteArray?)

    fun unloadGame()

    fun gameSummary(): RaGameSummary?

    fun achievementListSnapshot(): RaAchievementListSnapshot?

    fun shutdown()
}
