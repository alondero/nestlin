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

    val config = EmulatorConfig()  // Public for UI access
    val cpu: Cpu
    val ppu: Ppu
    val apu: Apu
    internal val memory: Memory  // internal for test access

    /**
     * Canonical ROM identity (issue #189): the parsed [GamePak] paired with the disk path it
     * was read from. Replaces what was previously split between `cpu.currentGame` and
     * `Application.currentRomPath`. Null before [load] is called.
     */
    var loadedRom: LoadedRom? = null
        private set

    /**
     * Resolved timing region for the current session (issue #189). Built once per [load]/[powerReset]
     * from `EmulatorConfig.regionOverride ?: loadedRom.gamePak.region ?: Region.NTSC`, then pushed
     * into [ppu] / [apu] and the [RunLoop] throttle. `EmulatorConfig.targetFps` now reads through
     * to `regionConfig.targetFps` (no more writeback — the previous writeback was a duplicated fact).
     */
    var regionConfig: RegionConfig = RegionConfig.NtscDefault
        private set

    // PPU "dot credit" accumulator (×10). Each CPU cycle adds region.ppuDotsPerCpuTimes10
    // and we emit one PPU tick per 10 credits: NTSC = exactly 3, PAL = 3,3,3,3,4 (avg 3.2).
    private var ppuDotCredit: Int = 0

    private val rewindSerializationScratch = SaveState.SerializationScratch()

    // --- Rewind (issue #52 + #189) ---
    // The ring buffer is constructed here; the state machine in `session/` owns the
    // IDLE/SCRUBBING/WAS_REWINDING transitions. Buffer itself is the same bounded-array backing
    // store the rewind feature has used since issue #52.
    //
    // `internal` so same-module tests can verify buffer state directly (RewindCaptureTest pulls
    // snapshots out of the ring to assert scrub determinism). External code should go through
    // [RewindStateMachine].
    internal val rewindBuffer = RewindBuffer(config.rewindCapacityFrames)
    // `lateinit` so the property can be declared above the init block that constructs it —
    // the lazy `runLoop` delegate below references it, and Kotlin's data-flow analysis
    // doesn't model "the lazy block fires after init".
    //
    // `internal` so external callers go through the thin delegations ([setRewindActive],
    // [isRewinding], [rewindBufferSize]) rather than reaching into the machine.
    internal lateinit var rewind: RewindStateMachine

    /**
     * Issue #270 — RA per-frame seam. Runs on the emulation thread at the
     * PPU's frame-completion boundary, BEFORE the rewind snapshot is captured.
     * Wired by [com.github.alondero.nestlin.ui.NestlinApplication] (or the
     * production caller) to `GameSessionCoordinator::evaluateFrameNext`.
     *
     * Nullable + volatile: nullable so non-RA paths (CLI replay, bootcheck,
     * tests) pay zero cost; volatile because the JavaFX thread installs it
     * at startup and the emulation thread reads it on every frame.
     *
     * The hook MUST NOT throw — it runs on the emulation thread inside the
     * frame-completion listener, so an uncaught exception would kill the
     * emulator. Production callers wrap in try/catch or use [GameSessionCoordinator]'s
     * own service-call defensive try.
     */
    @Volatile
    internal var preFrameCaptureHook: (() -> Unit)? = null

    /**
     * The emulation loop, owned here so [start]/[stop] can be called from the JavaFX app
     * thread without exposing the loop internals. Constructed lazily on first [start] so tests
     * that never run the loop (movie, replay, bootcheck, Mesen2 comparison) don't allocate it.
     *
     * Takes [rewind] via a provider lambda so this lazy block can be declared above the rewind
     * assignment in [init] without confusing Kotlin's init-order analysis.
     *
     * `internal` — external callers use [start] / [stop], not the loop object directly.
     */
    internal val runLoop: RunLoop by lazy {
        RunLoop(
            nestlin = this,
            config = config,
            rewindProvider = { rewind },
            clock = SystemClock,
        )
    }

    init {
        // Memory↔APU circular wiring goes through the factory (issue #22): the factory
        // builds Memory, hands it to Apu (DmaPort for DMC), then attaches Apu back to
        // Memory (for $4000-$401F register dispatch). After this, memory.apu is
        // non-null and stays that way for the lifetime of the Memory instance.
        Memory.createWithApu().also { (m, a) -> memory = m; apu = a }
        // Cpu's init wires `memory.stallSource = this` automatically — the previous
        // `memory.cpu = cpu` back-reference is replaced by the StallSource interface
        // (issue #190). The Cpu constructor also wires the production InterruptController
        // (PpuAddressedMemory as NMI source; mapper + APU as IRQ sources).
        cpu = Cpu(memory)
        ppu = Ppu(memory)

        // Rewind state machine (issue #189): the buffer + the dispatch closures are wired here;
        // the machine itself is testable independently because every side effect is a lambda.
        // Constructed BEFORE the frame-completion listener below so the listener can reference it.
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

        // One savestate per frame into the rewind ring. Registered on the long-lived PPU so it
        // survives ROM loads/resets; fires on the emulation thread at a clean frame boundary.
        //
        // Issue #270: a [preFrameCaptureHook] runs BEFORE [rewind.captureFrame] so the
        // RA runtime sees the just-completed frame's emulator state, then the rewind
        // snapshot captures a runtime+emulator pair that are in sync. Without this hook,
        // a rewind would rewind to a state where rcheevos's condition counters hadn't
        // yet observed the frame the snapshot represents — diagnosing scrub drift would
        // be a nightmare. The hook is nullable: headless / no-RA / test paths leave it
        // null and pay zero per-frame cost.
        ppu.addFrameCompletionListener {
            preFrameCaptureHook?.invoke()
            rewind.captureFrame { error ->
                // Capture failure runs on the emulation thread for EVERY frame, so an unhandled
                // throw here (e.g. a mapper with an incomplete saveState, or OOM building the
                // ~6 MB buffer) would kill the whole emulator and hang the UI on its join().
                // Rewind is a convenience feature, never worth crashing play for: log once,
                // disable it, and free the partial history so the game keeps running.
                System.err.println("[REWIND] Snapshot capture failed; disabling rewind: ${error.message}")
                config.rewindEnabled = false
                rewindBuffer.clear()
            }
        }
    }

    fun getController1() = memory.controller1
    fun getController2() = memory.controller2

    fun load(romPath: Path) {
        val data = romPath.load()
        val displayName = romPath.fileName.toString().removeSuffix(".nes").removeSuffix(".7z")
        val gamePak = data?.let { GamePak(it, displayName) }
        loadedRom = gamePak?.let { LoadedRom(it, romPath) }
        // cpu.currentGame is the canonical mapper-install sentinel (SaveState, mapper.load).
        // Keep it in sync with loadedRom; the path lives only in loadedRom from this point on.
        cpu.currentGame = gamePak
        memory.cheatEngine.replace(emptyList())
        applyRegion()
        // Rewind history is per-ROM: a snapshot made against ROM A can't be loaded into ROM B
        // (the savestate ROM/mapper guard would reject it). Drop it on every ROM swap.
        rewind.clearBuffer()
    }

    /**
     * Bytes-oriented companion to [load] for callers that already have the iNES image in hand
     * (test helpers that read from `src/test/resources/`, in-memory `GamePak` builders, FM2
     * replay tools that synthesise ROMs from disk + patch arrays, etc.).
     *
     * No filesystem IO, no working-directory assumption — the caller owns the bytes and the
     * display name. There is intentionally no [Path] associated with the loaded ROM, so
     * [loadedRom] is set without a [LoadedRom.path]; downstream code that needs the path
     * falls back to the caller-supplied [displayName].
     */
    fun loadBytes(romData: ByteArray, displayName: String = "nestest") {
        val gamePak = GamePak(romData, displayName)
        loadedRom = LoadedRom(gamePak, /* path = */ null)
        cpu.currentGame = gamePak
        memory.cheatEngine.replace(emptyList())
        applyRegion()
        rewind.clearBuffer()
    }

    /** The region currently in effect (after override + detection). */
    fun currentRegion(): Region = regionConfig.region

    /**
     * Resolve the effective region (manual override beats ROM auto-detection, which beats NTSC)
     * and push it into every timing-sensitive subsystem. Safe to call repeatedly — pushes through
     * `RegionConfig` which is a value object (issue #189: no more double-storage of the fact).
     */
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

    /**
     * Side-effect-free read of a CPU bus address for the Memory Editor (issue #168).
     * Delegates to [Memory.peek]; the same [memory] instance is reused across ROM
     * loads and resets, so a viewer holding this reference keeps working without
     * needing to reopen. See [Memory.peek] for the side-effect and thread-safety
     * contract.
     */
    fun peekMemory(address: Int): Byte = memory.peek(address)

    /**
     * Write a byte to a CPU bus address from the Memory Editor (issue #170).
     * Delegates to [Memory.poke], which applies full game-visible side effects
     * (the running game sees the value on its next read) except for the
     * blacklisted `$4014`/`$4016` I/O registers. See [Memory.poke].
     */
    fun pokeMemory(address: Int, value: Byte) = memory.poke(address, value)

    /** Current session's codes; debugger peeks and save states retain original storage. */
    val cheats: List<Cheat> get() = memory.cheatEngine.cheats

    /** Replace the complete list while emulation is stopped; a change starts a fresh rewind timeline. */
    fun setCheats(cheats: List<Cheat>) {
        check(loadedRom != null) { "Load a game before applying cheats." }
        if (cheats == this.cheats) return
        memory.cheatEngine.replace(cheats)
        rewind.clearBuffer()
    }

    fun powerReset() {
        cpu.reset()
        applyRegion()
        // A power-cycle is a fresh timeline; any rewind history predates this boot. Clearing
        // here also covers the Hard Reset path through GameSessionCoordinator.powerReset.
        rewind.clearBuffer()
    }

    /**
     * Clear the active ROM back to the empty boot screen. No cartridge, no
     * mapper, no expansion audio channels, no rewind history, no transient
     * engine state (CPU registers, internal RAM $0000-$07FF, controller
     * `pendingButtons`, etc. all return to power-on defaults). The service
     * state machine and any pending save-RAM flush are the caller's
     * responsibility — use
     * [com.github.alondero.nestlin.session.GameSessionCoordinator.unloadRom]
     * to coordinate the full sequence (which calls this as the last
     * emulator-level step after `service.unloadGame()`).
     *
     * Idempotent: calling [unload] when no ROM is loaded is a no-op.
     */
    fun unload() {
        if (loadedRom == null) return
        memory.cheatEngine.replace(emptyList())
        // Engine reset FIRST so the next loaded ROM doesn't see stale RAM,
        // a phantom controller press, or a wedged IRQ source from the
        // previous game. cpu.reset() (the same primitive powerReset uses)
        // zeroes work RAM, clears pendingButtons, and drops all
        // interrupt sources — leaving the engine in a true boot-screen
        // state before we tear down the cartridge below.
        cpu.reset()
        cpu.currentGame = null
        // Drop the mapper so $4020-$FFFF reads return open-bus, and so any
        // mapper-driven IRQ source stops asserting.
        memory.mapper = null
        // Drop any cart's expansion-audio channels (Mapper 19 / 24 / 26 / 5
        // / 16-submapper-5 etc.); without this an unloaded cart's voices
        // would keep ticking against the silent APU.
        apu.clearExpansionChannels()
        loadedRom = null
        // Back to the default region — there's no ROM header to derive
        // from. NTSC is the conservative default; the user can re-override
        // once they load a new ROM.
        applyRegion()
        rewind.clearBuffer()
    }

    /**
     * Soft reset: equivalent to pressing the NES RESET button. The CPU is
     * redirected to its RESET vector through the seven-cycle tick-by-tick
     * RESET bus sequence ([com.github.alondero.nestlin.cpu.MicrocodedReset]),
     * but **internal RAM ($0000-$07FF), PPU registers, A/X/Y and the status
     * flags (except I) are preserved** — the RESET line on real hardware
     * does NOT power-cycle the work RAM or the PPU's latched state, and it
     * does not clear the 6502's data registers either. Only the sequence's
     * vector fetch forces the interrupt disable flag and decrements S by
     * three (so S also changes on a soft reset).
     *
     * Used by the FM2 movie replayer when a row's `commands` field has bit 0
     * set (issue #125). The companion [powerReset] is what gets called for
     * bit 1 (the power-cycle case), and it goes through [Cpu.reset] which
     * DOES clear RAM via [com.github.alondero.nestlin.Memory.clear].
     *
     * Implementation note: we deliberately do NOT touch the rewind buffer. A
     * soft reset is a transition within the same session (the user can
     * still rewind across it to inspect what was happening before the RESET
     * button was pressed), unlike a power-cycle which [powerReset] treats as
     * a brand-new boot timeline.
     */
    fun softReset() {
        cpu.softReset()
    }

    /**
     * Engage or disengage rewind scrubbing (issue #52). Called from the UI thread on
     * hold/release of the Backspace key. While active and [EmulatorConfig.rewindEnabled], the
     * emulation loop walks backward through the rewind buffer at ~3× real-time, re-rendering each
     * scrubbed frame and muting audio; on release it resumes normal play from the scrubbed point.
     *
     * Delegates to [RewindStateMachine.setRewindActive] (issue #189).
     */
    fun setRewindActive(active: Boolean) {
        rewind.setRewindActive(active)
    }

    /** True while a rewind scrub pass is in progress (drives the on-screen indicator). */
    fun isRewinding(): Boolean = rewind.isRewinding()

    /** Number of frames currently retained in the rewind buffer (diagnostics/tests). */
    fun rewindBufferSize(): Int = rewindBuffer.size

    /**
     * Capture / restore seams for the optional RetroAchievements runtime
     * progress trailer embedded in v7+ save states (issue #271). The
     * application wires these to the
     * [com.github.alondero.nestlin.session.GameSessionCoordinator] once
     * that coordinator exists; the default values produce a file format
     * identical to a save taken with no service wired (zero-length
     * trailer), so every existing call site that ignores the bridge
     * continues to produce and consume byte-identical saves.
     *
     * Both are `@Volatile` because the production setter runs on the
     * JavaFX thread (Application.lazy sessionCoordinator block) and the
     * reader runs on the emulation thread (capture inside the per-frame
     * PPU frame-completion listener; restore inside the Backspace key
     * handler).
     */
    @Volatile var raProgressCapture: SaveState.ProgressCapture = SaveState.ProgressCapture { null }

    @Volatile var raProgressRestore: SaveState.ProgressRestore = SaveState.ProgressRestore { /* no-op */ }

    /** Write the current emulator state to [out]. Caller is responsible for closing. */
    fun saveState(out: OutputStream) = SaveState.save(this, out, raProgressCapture)

    /** Restore emulator state from [input]. Caller is responsible for closing. */
    fun loadState(input: InputStream) = SaveState.load(this, input, raProgressRestore)

    /** Convenience overload: write save state to a file path. */
    fun saveState(path: Path) {
        Files.newOutputStream(path).use { saveState(it) }
    }

    /** Convenience overload: read save state from a file path. */
    fun loadState(path: Path) {
        Files.newInputStream(path).use { loadState(it) }
    }

    /**
     * Load battery-backed SRAM from `saves/<rom-basename>.sav` into the current mapper's PRG-RAM.
     * No-op if the cartridge has no battery flag, no mapper PRG-RAM, or the file is absent/wrong size.
     * Must be called AFTER [powerReset] so the mapper exists.
     */
    fun loadBatteryRam(romPath: Path) {
        val game = cpu.currentGame ?: return
        if (!game.header.hasBattery) return
        val mapper = memory.mapper ?: return
        SaveRam.load(batteryRamPath(romPath), mapper)
    }

    /**
     * Persist the current mapper's battery-backed PRG-RAM to `saves/<rom-basename>.sav`.
     * No-op if the cartridge has no battery flag or the mapper has no PRG-RAM.
     */
    fun saveBatteryRam(romPath: Path) {
        val game = cpu.currentGame ?: return
        if (!game.header.hasBattery) return
        val mapper = memory.mapper ?: return
        SaveRam.save(batteryRamPath(romPath), mapper)
    }

    /** Flush only if the mapper reports its battery RAM has been written since the last flush. */
    fun flushBatteryRamIfDirty(romPath: Path) {
        val mapper = memory.mapper ?: return
        if (!mapper.batteryDirty) return
        saveBatteryRam(romPath)
    }

    private fun batteryRamPath(romPath: Path): Path {
        val base = romPath.fileName.toString().removeSuffix(".nes").removeSuffix(".7z")
        return Paths.get("saves", "$base.sav")
    }

    /**
     * Advance the machine by exactly one CPU cycle, ticking the PPU the correct
     * number of dots for the active region (3 for NTSC, 3-or-4 for PAL averaging
     * 3.2). Extracted so tests can drive emulation at the right ratio without
     * re-implementing the loop. APU and CPU each tick once per CPU cycle.
     */
    fun stepCpuCycle() {
        ppuDotCredit += regionConfig.region.ppuDotsPerCpuTimes10
        while (ppuDotCredit >= 10) {
            ppu.tick()
            ppuDotCredit -= 10
        }
        apu.tick()
        cpu.tick()
    }

    fun start() = runLoop.start()

    fun stop() {
        runLoop.stop()
        // `runLoop.stop()` already cleared `apu.outputMuted` defensively. We additionally
        // clear the rewind-active flag here so a subsequent start() doesn't resume mid-scrub.
        // The state machine's own state catches up on the next `tick()` (SCRUBBING→WAS_REWINDING→IDLE).
        rewind.setRewindActive(false)
    }

    // ---------------------------------------------------------------------------------------
    // Helpers for [RewindStateMachine] closures (issue #189). Each lambda captures `this` —
    // the state machine does the transitions; we expose the per-tick side effects here.
    // ---------------------------------------------------------------------------------------

    /** Serialise the current state into a savestate stream — used by [RewindStateMachine.saveState]. */
    private fun saveCurrentStateTo(out: OutputStream) {
        // Issue #271: thread the configured RA progress bridge into every
        // rewind snapshot. Without this, every per-frame rewind capture
        // would produce a zero-length trailer (the SaveState default) and
        // the runtime progress would never ride alongside the snapshot —
        // defeating the central property the issue requires.
        SaveState.save(this, out, raProgressCapture, serializationScratch = rewindSerializationScratch)
    }

    /** Restore from a savestate blob — used by [RewindStateMachine.loadState]. */
    private fun loadCurrentStateFromBytes(bytes: ByteArray, length: Int) {
        // Issue #271: pair counterpart to saveCurrentStateTo. The
        // rewind loader routes through the same restore callback as the
        // public loadState, so the runtime timeline stays in sync with
        // the emulator timeline on every scrub step.
        SaveState.load(this, java.io.ByteArrayInputStream(bytes, 0, length), raProgressRestore)
    }

    /**
     * Drive the emulator to the next frame boundary so the render listener fires and the
     * canvas updates. Clears any stale frame-complete latch first, and bails if the emulator
     * is stopped mid-pass.
     */
    private fun runOneFrameForRender() {
        ppu.frameJustCompleted()  // consume any stale one-shot latch from normal play
        while (runLoop.isRunning) {
            stepCpuCycle()
            if (ppu.frameJustCompleted()) return
        }
    }

    /**
     * Sleep ~one display frame between rewind steps so scrubbing runs at roughly display rate.
     * Each step moves back [RewindStateMachine.framesPerStep] frames, so the apparent backward
     * speed is ~3× real-time. Honors the throttle toggle: with throttling off (e.g. Tab
     * fast-forward), scrubbing runs as fast as the host allows.
     */
    private fun paceRewindFrame() {
        if (!config.speedThrottlingEnabled) return
        val frameNanos = regionConfig.targetFrameTimeNanos
        SystemClock.sleepNanos(frameNanos)
    }

    /**
     * Idle sleep when rewind is held against an empty buffer — keeps the emulation thread off the
     * CPU instead of busy-spinning. [paceRewindFrame] is skipped when throttling is off, so the
     * state machine calls us unconditionally on an empty buffer.
     */
    private fun parkRewindBufferEmpty() {
        SystemClock.sleepNanos(EMPTY_REWIND_PARK_NANOS)
    }

    private companion object {
        // Idle sleep when rewind is held against an empty buffer — keeps the emulation thread
        // off the CPU instead of busy-spinning (paceRewindFrame is skipped when throttling is off).
        // 16 ms ≈ one display frame.
        private const val EMPTY_REWIND_PARK_NANOS = 16_000_000L
    }
}

class BadHeaderException(message: String) : RuntimeException(message)
