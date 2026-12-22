# ADR-0009: Session, UI threading, and ROM-lifecycle decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** ROM loading, battery persistence, optional RetroAchievements preparation, rewind, movies, and JavaFX UI teardown all cross the same lifecycle boundary. The ordering and thread ownership rules were previously carried by large comments in `Application.kt` and `GameSessionCoordinator.kt`.

## Decision

### One lifecycle boundary

- `GameSessionCoordinator` is the single boundary for ROM install, replacement, power reset, unload, and shutdown. UI, CLI, tests, movies, and tools use the same ordering rather than duplicating sequences.
- The coordinator owns emulator/service state transitions. Host-specific effects — scene-graph updates, file chooser state, input hooks, movie sessions, save-slot menus, and visible notifications — remain behind application hooks.
- `onBeforeRomChange` runs before any emulator mutation. Movie sessions are cancelled there because a movie is meaningless once the ROM identity or mapper changes.
- `onAfterRomChange` runs after the new ROM has been installed, reset, battery-restored, and presented to the service. UI identity refresh belongs there.
- Shutdown does not fire the post-change hook: there is no new ROM identity for a disappearing application to observe.

### ROM replacement ordering

For a disk-backed replacement or power reset the order is:

1. fire `onBeforeRomChange`;
2. flush the old ROM's battery RAM;
3. unload the service game;
4. install the new ROM content;
5. power-reset the machine;
6. restore the new ROM's battery RAM;
7. prepare the service for the new game; and
8. fire `onAfterRomChange`.

A bytes-only load has no `.sav` path, but the service still sees the same unload/prepare state machine. Plain `.nes` loads hash the same bytes that the emulator installs, avoiding a time-of-check/time-of-use mismatch. Archive loads install extracted bytes directly.

### Threading and pause-sensitive operations

- The emulation thread owns live machine mutation. UI actions that save, load, reset, or inspect mutable machine state must use the pause/coordination path rather than racing the emulation loop.
- Lifecycle hooks are notification points, not thread-management primitives. The application still owns starting and stopping the emulation thread.
- Pause-state clearing must happen synchronously between the coordinator call and `startEmulation`. It is not placed inside a deferred UI hook because that races the first emulation iteration.
- JavaFX mutations hop to the JavaFX thread. Machine mutations remain on the emulation thread or run while it is paused.

### Failure and shutdown rules

- Service failure does not prevent gameplay. The fallback is the no-op RetroAchievements service and the UI reflects service absence rather than crashing the emulator.
- `GameSessionCoordinator.shutdown` is idempotent and guarded atomically. Two racing callers cannot both unload and destroy the native handle. Cleanup exceptions during process shutdown are logged rather than allowed to strand the native client or exit the JVM through an unrelated error.
- The native service is destroyed only after the HTTP bridge is stopped. No thread may call into a freed façade handle.
- Corrupt native libraries, missing libraries, JNA linkage failures, and absent optional capabilities degrade to no-op behaviour instead of crashing startup.

### Generations, notifications, and frame ordering

- Boot placards, the achievements window, image fetches, and sign-in completion use generation counters. A slow asynchronous result from a previous ROM or sign-in generation must not publish into the current ROM's UI.
- Unlock notifications are FIFO; system notifications occupy a single slot. ROM changes bump or clear them so stale banners do not cross game boundaries.
- The per-frame RetroAchievements evaluation hook runs before rewind snapshot capture. A rewound timeline therefore contains the runtime progress that belongs to that frame rather than progress from a later frame.
- The frame counter resets to zero on every successful prepare. “Frame zero of this ROM” means the same thing after boot, power reset, and service re-prepare.
- rcheevos memory reads use the side-effect-free `Memory.peek` path. Achievement evaluation must not advance controller shift registers, clear PPU/APU flags, or mutate open bus.
- Service exceptions inside per-frame evaluation are contained and redacted. A service bug must not escape into the emulation thread or leak credentials.

### Rewind state ownership

- The rewind ring owns its snapshot backing arrays. A backing array may be reused only after the snapshot it belonged to has left the active timeline; retained snapshots must remain stable for as long as they are reachable. Restore uses only the snapshot's valid prefix.
- The newest snapshot is the head of the rewind timeline. Scrubbing removes newer snapshots and never removes the single oldest snapshot, so holding rewind past the start parks on the oldest available state instead of failing.
- Capturing again after a rewind appends to the shortened timeline. Scrubbed-away frames are intentionally rewritten rather than preserved as an alternate future.
- `WAS_REWINDING` is a real state because leaving a scrub has one-shot audio/throttle transition behaviour. Encoding that boundary in the state machine avoids a parallel “was scrubbing” flag in the run loop.
- Re-rendered rewind frames must not be captured back into the ring. Capture failure disables rewind and clears partial history rather than killing the emulation thread.

### UI presentation choices

- UI frames pass through `RgbFrameBuffer`, which has three buffers: one owned by the producer, one holding the newest complete frame, and one owned by the display. Only role swaps hold the lock; conversion and upload happen outside it. A buffer must not be kept or read after its owner has given it back.
- Canvas plus `GraphicsContext.isImageSmoothing = false` is the rendering path because JavaFX `ImageView.isSmooth` is unreliable on the Windows D3D pipeline. This preserves nearest-neighbour scaling across pipelines.
- The memory editor polls visible rows at a fixed UI rate under ADR-0001 rather than observing every memory write.
- Battery-backed RAM is flushed periodically rather than on every write. A crash can lose only the small interval, while normal write bursts do not cause repeated disk I/O.

## Consequences

- New ROM-lifecycle entry points must go through the coordinator rather than copying a sequence that looks equivalent.
- Tests should use recording service fakes and hook assertions for ordering. They should not infer correctness from UI side effects alone.
- Any new asynchronous UI completion needs a generation or equivalent stale-result guard before it can publish.

## References

- ADR-0001, `GameSessionCoordinatorTest`, `GameSessionCoordinatorShutdownIdempotencyTest`, `SessionLazyInitRegressionTest`, and issues #52, #168, #266, #269, #270, #271, #272, #288, and #316.
