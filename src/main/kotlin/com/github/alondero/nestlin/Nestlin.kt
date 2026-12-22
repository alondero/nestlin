package com.github.alondero.nestlin

import com.github.alondero.nestlin.cpu.Cpu
import com.github.alondero.nestlin.cheat.Cheat
import com.github.alondero.nestlin.file.load
import com.github.alondero.nestlin.gamepak.GamePak
import com.github.alondero.nestlin.ppu.Ppu
import com.github.alondero.nestlin.rewind.RewindBuffer
import com.github.alondero.nestlin.session.LoadedRom
import com.github.alondero.nestlin.session.RegionConfig
import com.github.alondero.nestlin.session.RewindStateMachine
import com.github.alondero.nestlin.session.RunLoop
import com.github.alondero.nestlin.session.SystemClock
import com.github.alondero.nestlin.ui.FrameListener
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class Nestlin {

    val config = EmulatorConfig()
    val cpu: Cpu
    val ppu: Ppu
    val apu: Apu
    internal val memory: Memory

    var loadedRom: LoadedRom? = null
        private set

    var regionConfig: RegionConfig = RegionConfig.NtscDefault
        private set

    internal var ppuDotCredit: Int = 0

    private val rewindSerializationScratch = SaveState.SerializationScratch()

    internal val rewindBuffer = RewindBuffer(config.rewindCapacityFrames)
    internal lateinit var rewind: RewindStateMachine

    @Volatile
    internal var preFrameCaptureHook: (() -> Unit)? = null

    private val batchedCore by lazy { BatchedCore(this) }

    internal val runLoop: RunLoop by lazy {
        RunLoop(
            nestlin = this,
            config = config,
            rewindProvider = { rewind },
            clock = SystemClock,
        )
    }

    init {
        Memory.createWithApu().also { (m, a) -> memory = m; apu = a }
        cpu = Cpu(memory)
        ppu = Ppu(memory)

        rewind = RewindStateMachine(
            buffer = rewindBuffer,
            saveState = { out -> saveCurrentStateTo(out) },
            loadState = { bytes, length -> loadCurrentStateFromBytes(bytes, length) },
            renderOneFrame = { runOneFrameForRender() },
            setMuted = { muted -> apu.outputMuted = muted },
            paceFrame = { paceRewindFrame() },
            park = { parkRewindBufferEmpty() },
            isGameLoaded = { loadedRom != null },
            isEnabled = { config.rewindEnabled },
        )

        ppu.addFrameCompletionListener {
            preFrameCaptureHook?.invoke()
            rewind.captureFrame { error ->
                System.err.println("[REWIND] Snapshot capture failed; disabling rewind: ${error.message}")
                config.rewindEnabled = false
                rewindBuffer.clear()
            }
        }
    }

    fun getController1() = memory.controller1
    fun getController2() = memory.controller2
    fun getController3() = memory.controller3
    fun getController4() = memory.controller4

    fun load(romPath: Path) {
        val data = romPath.load()
        val displayName = romPath.fileName.toString().removeSuffix(".nes").removeSuffix(".7z")
        val gamePak = data?.let { GamePak(it, displayName) }
        loadedRom = gamePak?.let { LoadedRom(it, romPath) }
        cpu.currentGame = gamePak
        memory.cheatEngine.replace(emptyList())
        applyRegion()
        rewind.clearBuffer()
    }

    fun loadBytes(romData: ByteArray, displayName: String = "nestest") {
        val gamePak = GamePak(romData, displayName)
        loadedRom = LoadedRom(gamePak,  null)
        cpu.currentGame = gamePak
        memory.cheatEngine.replace(emptyList())
        applyRegion()
        rewind.clearBuffer()
    }

    fun currentRegion(): Region = regionConfig.region

    fun applyRegion() {
        regionConfig = RegionConfig(config.regionOverride ?: cpu.currentGame?.region ?: Region.NTSC)
        ppu.region = regionConfig.region
        apu.region = regionConfig.region
    }

    fun currentGameName(): String = loadedRom?.gamePak?.name ?: "No Game Loaded"

    fun addFrameListener(listener: FrameListener) {
        ppu.addFrameListener(listener)
    }

    fun enableLogging() {
        cpu.enableLogging()
    }

    fun getAudioSamples(): ShortArray = apu.getAudioSamples()
    fun getAudioSamples(output: ShortArray): Int = apu.getAudioSamples(output)
    fun getAudioBufferCapacity(): Int = apu.audioBufferCapacity()
    fun getAudioSampleRateHz(): Double = apu.outputSampleRateHz()

    fun ppuMask(): Int = memory.ppuAddressedMemory.mask.register.toUnsignedInt()

    fun peekMemory(address: Int): Byte = memory.peek(address)

    fun pokeMemory(address: Int, value: Byte) = memory.poke(address, value)

    val cheats: List<Cheat> get() = memory.cheatEngine.cheats

    fun setCheats(cheats: List<Cheat>) {
        check(loadedRom != null) { "Load a game before applying cheats." }
        if (cheats == this.cheats) return
        memory.cheatEngine.replace(cheats)
        rewind.clearBuffer()
    }

    fun powerReset() {
        cpu.reset()
        applyRegion()
        rewind.clearBuffer()
    }

    internal fun initialiseCartridgeForSaveStateLoad() {
        val game = cpu.currentGame ?: throw IllegalStateException("No game loaded; cannot load state")
        memory.readCartridge(game)
    }

    fun unload() {
        if (loadedRom == null) return
        memory.cheatEngine.replace(emptyList())
        cpu.reset()
        cpu.currentGame = null
        memory.mapper = null
        apu.clearExpansionChannels()
        loadedRom = null
        applyRegion()
        rewind.clearBuffer()
    }

    fun softReset() {
        cpu.softReset()
    }

    fun setRewindActive(active: Boolean) {
        rewind.setRewindActive(active)
    }

    fun isRewinding(): Boolean = rewind.isRewinding()

    fun rewindBufferSize(): Int = rewindBuffer.size

    fun clearRewindHistory() {
        rewind.clearBuffer()
    }

    @Volatile var raProgressCapture: SaveState.ProgressCapture = SaveState.ProgressCapture { null }

    @Volatile var raProgressRestore: SaveState.ProgressRestore = SaveState.ProgressRestore {  }

    fun saveState(out: OutputStream) = SaveState.save(this, out, raProgressCapture)

    fun loadState(input: InputStream) = SaveState.load(this, input, raProgressRestore)

    fun saveState(path: Path) {
        Files.newOutputStream(path).use { saveState(it) }
    }

    fun loadState(path: Path) {
        Files.newInputStream(path).use { loadState(it) }
    }

    fun loadBatteryRam(romPath: Path) {
        val game = cpu.currentGame ?: return
        if (!game.header.hasBattery) return
        val mapper = memory.mapper ?: return
        SaveRam.load(batteryRamPath(romPath), mapper)
    }

    fun saveBatteryRam(romPath: Path) {
        val game = cpu.currentGame ?: return
        if (!game.header.hasBattery) return
        val mapper = memory.mapper ?: return
        SaveRam.save(batteryRamPath(romPath), mapper)
    }

    fun flushBatteryRamIfDirty(romPath: Path) {
        val mapper = memory.mapper ?: return
        if (!mapper.batteryDirty) return
        saveBatteryRam(romPath)
    }

    private fun batteryRamPath(romPath: Path): Path {
        val base = romPath.fileName.toString().removeSuffix(".nes").removeSuffix(".7z")
        return Paths.get("saves", "$base.sav")
    }

    fun stepCpuCycle() {
        ppuDotCredit += regionConfig.region.ppuDotsPerCpuTimes10
        while (ppuDotCredit >= 10) {
            ppu.tick()
            ppuDotCredit -= 10
        }
        apu.tick()
        cpu.tick()
    }

    fun advance(maxCycles: Int): Int = batchedCore.advance(maxCycles)

    fun runFrame() {
        ppu.frameJustCompleted()
        do {
            batchedCore.advance(Int.MAX_VALUE)
        } while (!ppu.frameJustCompleted())
    }

    fun start() = runLoop.start()

    fun stop() {
        runLoop.stop()
        rewind.setRewindActive(false)
    }


    private fun saveCurrentStateTo(out: OutputStream) {
        SaveState.save(this, out, raProgressCapture, serializationScratch = rewindSerializationScratch)
    }

    private fun loadCurrentStateFromBytes(bytes: ByteArray, length: Int) {
        SaveState.load(this, java.io.ByteArrayInputStream(bytes, 0, length), raProgressRestore)
    }

    private fun runOneFrameForRender() {
        ppu.frameJustCompleted()
        while (runLoop.isRunning) {
            batchedCore.advance(MAX_RENDER_SLICE)
            if (ppu.frameJustCompleted()) return
        }
    }

    private fun paceRewindFrame() {
        if (!config.speedThrottlingEnabled) return
        val frameNanos = regionConfig.targetFrameTimeNanos
        SystemClock.sleepNanos(frameNanos)
    }

    private fun parkRewindBufferEmpty() {
        SystemClock.sleepNanos(EMPTY_REWIND_PARK_NANOS)
    }

    private companion object {
        private const val EMPTY_REWIND_PARK_NANOS = 16_000_000L
        private const val MAX_RENDER_SLICE = 1789
    }
}

class BadHeaderException(message: String) : RuntimeException(message)
