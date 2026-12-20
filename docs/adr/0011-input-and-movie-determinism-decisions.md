# ADR-0011: Input and movie-determinism decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** Controller hardware, live input devices, movie recording/playback, and debug inspection all share the `$4016`/`$4017` read path. The boundaries and determinism rules were previously documented mostly in implementation comments.

## Decision

### Controller hardware and ownership

- `StrobeRegister` is a pure hardware model. It knows nothing about keyboards, gamepads, movies, or UI state; callers supply the current button bitmap.
- `Controller` is the thin orchestration point that combines the hardware register with an `InputSource`. `InputSource` is the single named answer to “who feeds this controller right now.”
- While strobe is high, the shift register mirrors the current button bitmap. This transparent-latch behaviour is hardware, not a convenience cache.
- While strobe is low, reads consume the shift register least-significant bit first and shift in ones. Every read is ORed with the controller open-bus mask.
- Button bitmap changes flow through one mutation point so the strobe-high mirror cannot be forgotten. Bitmaps are masked to eight bits defensively.
- Inspection uses `peek`, which computes the same next bit without advancing the shift register. Debug tools must not desynchronise a game's input polling.
- Transient pending keyboard input is not save-state data. After a load it is reseeded from the loaded live bitmap so stale input cannot leak into a fresh timeline.
- Pending-input buffering is exposed through the parent-level `PendingInput` bitmap contract. Input consumers depend on that seam rather than the movie package's mutable `PendingInputBuffer` implementation; `Controller` remains the owner of pending/commit state.

### Input devices

- A controller port is the console socket; an input device is the thing plugged into it. Different devices may speak different protocols on the same port.
- An empty port returns the open-bus-only byte.
- The Zapper is conventionally meaningful on port 2. A Zapper configured on port 1 reads as inert rather than feeding a game impossible port-1 light data.
- Zapper bit polarity is hardware-correct: trigger bit set means pressed; light bit clear means bright detected and set means dark. The issue-text inversion is deliberately rejected in favour of NESdev/Mesen2 evidence.
- Zapper gameplay reads sample the live PPU frame. The debug-view `peek` uses an aim-plus-brightness snapshot captured on the emulation thread when each frame completes; it never samples live PPU state from a UI or service thread, and a snapshot is ignored after the aim moves.

### FM2 format and deterministic replay

- Nestlin reads and writes the text FM2 form because human-readable diffable repros are the point of the format.
- FM2 pad characters use the fixed on-disk order `R L D U T S B A`, which is the reverse of Nestlin's internal bit order. The mapping is explicit rather than implied by bitmap order.
- FM2 `romChecksum` is Base64 of the raw MD5 over PRG then CHR, excluding the iNES header and optional trainer. PRG-RAM is excluded. This matches FCEUX interchange byte-for-byte.
- Row N is the input visible during frame N. Input is latched once per frame before that frame is emulated; removing within-frame input jitter is what makes replay deterministic.
- Hard reset dominates soft reset when both command bits appear. FDS/VS/NMI command bits are preserved on disk but do not affect plain NES replay yet.
- The service-runtime reset hook runs after the CPU reset so RetroAchievements runtime progress follows the same reset timeline. Headless/test callers may omit that hook.

### Live recording and playback

- Live recording captures the button value frozen for the frame that just ended, then commits pending keyboard input for the next frame. Headless recording is the degenerate case where pending input does not change mid-frame.
- Live playback primes row zero immediately, then advances rows from the natural PPU frame boundary with throttling still enabled. Headless replay advances rows through a deterministic frame-stepping seam with throttling removed.
- Playback is finished only after the last frame has run, not when the row list is first exhausted. Priming a one-row movie must not immediately mark completion.
- Hooks installed by recorder/player sessions are detached at session end. The application owns visual state such as PLAY/REC indicators.
- The frame-end input latch runs after render observers have seen the completed frame, preserving the boundary between the frame just rendered and input for the next frame.

## Consequences

- Movie-related behaviour belongs in input/movie seams, not inside the pure shift-register hardware model.
- Replay tests should assert deterministic state and frame fingerprints rather than relying on wall-clock timing.
- Input-device additions must implement both the gameplay read protocol and the side-effect-free inspection contract.

## References

- `ZapperTest`, input-source and controller tests, FM2 round-trip/replay tests, ADR-0005, and issues #52, #123, #125, #168, #191, #209, and #219.
