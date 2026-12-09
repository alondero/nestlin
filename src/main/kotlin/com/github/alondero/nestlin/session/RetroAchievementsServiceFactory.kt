package com.github.alondero.nestlin.session

object RetroAchievementsServiceFactory {

    fun create(forceNoOp: Boolean = false): RetroAchievementsService {
        if (forceNoOp) return NoOpRetroAchievementsService
        return NativeRetroAchievementsService.load() ?: NoOpRetroAchievementsService
    }

    fun isNativeLibraryAvailable(): Boolean = RaFacadeBindings.load() != null

    fun rcheevosVersion(): String? = RaFacadeBindings.load()?.ra_facade_rcheevos_version()
}
