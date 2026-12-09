package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.util.Redactor
import java.nio.file.Path

data class GameSessionHooks(
    val onBeforeRomChange: () -> Unit = {},

    val onAfterRomChange: (LoadedRom?) -> Unit = {},

    val onServiceCallStart: () -> Unit = {},

    val onServiceCallEnd: () -> Unit = {},
) {
    companion object {
        val NONE: GameSessionHooks = GameSessionHooks()
    }
}

class GameSessionCoordinator(
    val nestlin: Nestlin,
    val service: RetroAchievementsService,
    val hooks: GameSessionHooks = GameSessionHooks.NONE,
    val placardController: RaBootPlacardController = RaBootPlacardController(),
    val notificationController: RaNotificationController = RaNotificationController(),
    val achievementsController: RaAchievementsController? = null,
    val onAchievementEvent: ((RaAchievementEvent) -> Unit)? = null,
    private val romHasher: RomHasher = Sha256RomHasher,
    val prepareTimeoutMillis: Long = DEFAULT_PREPARE_TIMEOUT_MS,
) {

    init {
        nestlin.preFrameCaptureHook = { evaluateFrameNext() }
        installServiceNotificationListener()
        installServiceAchievementEventListener()
    }

    @Volatile
    private var frameCounter: Long = 0L

    private val shutdownCalled: java.util.concurrent.atomic.AtomicBoolean =
        java.util.concurrent.atomic.AtomicBoolean(false)

    private fun installMemoryReader() {
        val reader = peekReader(nestlin.memory)
        runService { service.installMemoryReader(reader) }
    }

    private fun installServiceNotificationListener() {
        val native = service as? NativeRetroAchievementsService ?: return
        native.notificationListener = { n -> publishNotification(n) }
    }

    private fun installServiceAchievementEventListener() {
        val native = service as? NativeRetroAchievementsService ?: return
        val listener = onAchievementEvent ?: return
        native.achievementEventListener = listener
    }

    private fun publishNotification(n: RaNotification) {
        when (n) {
            is UnlockNotification -> notificationController.publishUnlock(
                achievementId = n.achievementId,
                title = n.title,
                description = n.description,
                points = n.points,
                badgeUrl = n.badgeUrl,
                nowMillis = System.currentTimeMillis(),
            )
            is SystemNotification -> notificationController.publishSystem(
                severity = n.severity,
                message = n.message,
                nowMillis = System.currentTimeMillis(),
            )
        }
    }

    fun evaluateFrameNext() {
        if (nestlin.loadedRom == null) return
        val idx = frameCounter
        frameCounter = idx + 1
        try {
            service.evaluateFrame(idx)
        } catch (t: Throwable) {
            System.err.println(
                "[GAME-SESSION] evaluateFrame threw ${t.javaClass.simpleName}: " +
                    Redactor.redactMessage(t.message)
            )
        }
    }

    fun loadRom(path: Path, archiveEntryName: String? = null) {
        val oldPath = nestlin.loadedRom?.sourcePath
        hooks.onBeforeRomChange()
        bumpGenerations()
        notificationController.markRomChange()
        if (oldPath != null) {
            nestlin.saveBatteryRam(oldPath)
        }
        runService { service.unloadGame() }
        val content = try {
            if (path.toString().lowercase().endsWith(".7z")) {
                RomContentExtractor.extract(path, romHasher, archiveEntryName)
            } else {
                val bytes = RomArchiveReader.readPlain(path)
                RomContentExtractor.fromBytes(
                    bytes = bytes,
                    displayName = path.fileName.toString().substringBeforeLast('.'),
                    sourcePath = path,
                    hasher = romHasher,
                )
            }
        } catch (e: RomArchiveException) {
            publishServiceUnavailable(e.message ?: "Could not load ROM")
            throw e
        }
        if (path.toString().lowercase().endsWith(".7z")) {
            nestlin.loadBytes(content.bytes, displayName = content.displayName)
        } else {
            nestlin.load(path)
        }
        nestlin.powerReset()
        nestlin.loadBatteryRam(path)
        prepareServiceForCurrent(content)
        hooks.onAfterRomChange(nestlin.loadedRom)
    }

    fun loadBytes(romData: ByteArray, displayName: String = "nestest") {
        val oldPath = nestlin.loadedRom?.sourcePath
        hooks.onBeforeRomChange()
        bumpGenerations()
        notificationController.markRomChange()
        if (oldPath != null) nestlin.saveBatteryRam(oldPath)
        runService { service.unloadGame() }
        val content = RomContentExtractor.fromBytes(romData, displayName, hasher = romHasher)
        nestlin.loadBytes(content.bytes, displayName)
        nestlin.powerReset()
        prepareServiceForCurrent(content)
        hooks.onAfterRomChange(nestlin.loadedRom)
    }

    fun powerReset() {
        val rom = nestlin.loadedRom ?: return
        val cheats = nestlin.cheats
        val path = rom.sourcePath
        if (path != null) {
            hooks.onBeforeRomChange()
            bumpGenerations()
            notificationController.markRomChange()
            nestlin.saveBatteryRam(path)
            runService { service.unloadGame() }
            val content = RomContentExtractor.extract(path, romHasher)
            nestlin.load(path)
            nestlin.setCheats(cheats)
            nestlin.powerReset()
            nestlin.loadBatteryRam(path)
            prepareServiceForCurrent(content)
            hooks.onAfterRomChange(nestlin.loadedRom)
        } else {
            hooks.onBeforeRomChange()
            bumpGenerations()
            notificationController.markRomChange()
            runService { service.unloadGame() }
            nestlin.powerReset()
            val info = GameSessionInfo.fromLegacy(rom, nestlin.regionConfig.region)
            prepareServiceForCurrentFromInfo(info)
            hooks.onAfterRomChange(nestlin.loadedRom)
        }
    }

    fun softReset() {
        nestlin.softReset()
        runService { service.resetRuntime() }
    }

    fun unloadRom() {
        hooks.onBeforeRomChange()
        bumpGenerations()
        notificationController.markRomChange()
        nestlin.loadedRom?.sourcePath?.let { nestlin.saveBatteryRam(it) }
        runService { service.unloadGame() }
        nestlin.unload()
        placardController.clear()
        achievementsController?.clear()
        hooks.onAfterRomChange(null)
    }

    fun shutdown() {
        if (!shutdownCalled.compareAndSet(false, true)) return
        try {
            nestlin.loadedRom?.sourcePath?.let { nestlin.saveBatteryRam(it) }
            runService { service.unloadGame() }
            runService { service.shutdown() }
        } catch (t: Throwable) {
            System.err.println(
                "[GAME-SESSION] shutdown cleanup failed: " +
                    "${t.javaClass.simpleName}: ${t.message}"
            )
        }
    }

    fun captureProgress(): ByteArray? {
        return if (nestlin.loadedRom == null) null
        else runService { service.serializeProgress() }
    }

    fun restoreProgress(progress: ByteArray?) {
        if (nestlin.loadedRom == null) return
        runService { service.restoreProgress(progress) }
    }

    fun evaluateFrame(frameIndex: Long) {
        if (nestlin.loadedRom == null) return
        runService { service.evaluateFrame(frameIndex) }
    }

    fun resetServiceRuntime() {
        if (nestlin.loadedRom == null) return
        runService { service.resetRuntime() }
    }

    private fun prepareServiceForCurrent(content: RomContent) {
        val info = GameSessionInfo.from(content, nestlin.regionConfig.region)
        prepareServiceForCurrentFromInfo(info)
    }

    private fun prepareServiceForCurrentFromInfo(info: GameSessionInfo) {
        frameCounter = 0L
        installMemoryReader()
        val signedIn = service.isSignedIn()
        if (!signedIn) {
            runService { service.prepareGame(info, prepareTimeoutMillis) }
            placardController.publish(BootPlacardEvent.SignedOut(placardController.generation))
            return
        }
        val prepared = runService {
            try {
                service.prepareGame(info, prepareTimeoutMillis)
            } catch (t: Throwable) {
                System.err.println(
                    "[GAME-SESSION] prepareGame threw ${t.javaClass.simpleName}: " +
                        Redactor.redactMessage(t.message)
                )
                false
            }
        }
        if (!prepared) {
            publishServiceUnavailable("Achievement service did not respond within ${prepareTimeoutMillis}ms")
            return
        }
        val summary = runService { service.gameSummary() }
        if (summary == null) {
            placardController.publish(BootPlacardEvent.Unrecognized(
                generation = placardController.generation,
                displayName = info.displayName,
                virtualFilename = info.virtualFilename,
            ))
            return
        }
        if (summary.hasCoreAchievements) {
            placardController.publish(BootPlacardEvent.Recognized(
                generation = placardController.generation,
                summary = summary,
                badgeImage = null,
            ))
        } else {
            placardController.publish(BootPlacardEvent.RecognizedNoCore(
                generation = placardController.generation,
                summary = summary,
            ))
        }
    }

    private fun publishServiceUnavailable(cause: String) {
        try {
            placardController.publish(BootPlacardEvent.ServiceUnavailable(
                generation = placardController.generation,
                cause = cause,
            ))
        } catch (_: Exception) {
        }
    }

    fun restartForAchievements() {
        val rom = nestlin.loadedRom ?: run {
            bumpGenerations()
            return
        }
        val path = rom.sourcePath
        if (path != null) {
            loadRom(path)
        } else {
            loadBytes(rom.gamePak.rawBytes, rom.gamePak.name)
        }
    }

    private inline fun <T> runService(block: () -> T): T {
        hooks.onServiceCallStart()
        try {
            return block()
        } finally {
            hooks.onServiceCallEnd()
        }
    }

    private fun bumpGenerations() {
        placardController.bumpGeneration()
        achievementsController?.bumpGeneration()
    }

    companion object {
        const val DEFAULT_PREPARE_TIMEOUT_MS: Long = 10_000L
    }
}
