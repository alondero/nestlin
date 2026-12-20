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
- Save-state format v15 adds controllers 3 and 4 plus the two Four Score adapter shift states. The adapter state is present in every v15 stream so multitap shift position survives even when a state is captured between controller strobes.
- Pending-input buffering is exposed through the parent-level `PendingInput` bitmap contract. Input consumers depend on that seam rather than the movie package's mutable `PendingInputBuffer` implementation; `Controller` remains the owner of pending/commit state.

### Input devices

- A controller port is the console socket; an input device is the thing plugged into it. Different devices may speak different protocols on the same port.
- An empty port returns the open-bus-only byte.
- The Zapper is conventionally meaningful on port 2. A Zapper configured on port 1 reads as inert rather than feeding a game impossible port-1 light data.
- Zapper bit polarity is hardware-correct: trigger bit set means pressed; light bit clear means bright detected and set means dark. The issue-text inversion is deliberately rejected in favour of NESdev/Mesen2 evidence.
- Zapper gameplay reads sample the live PPU frame. The debug-view `peek` uses an aim-plus-brightness snapshot captured on the emulation thread when each frame completes; it never samples live PPU state from a UI or service thread, and a snapshot is ignored after the aim moves.
- Four Score multiplexing uses controllers 1 and 3 on `$4016` and controllers 2 and 4 on `$4017`. Each port serialises its two gamepads least-significant bit first, followed by the port signature bit (`$4016` bit 19, `$4017` bit 18), and then ones. The two-port adapter is selected as one input-device pair rather than as two independent gamepads.

### FM2 format and deterministic replay

- Nestlin reads and writes the text FM2 form because human-readable diffable repros are the point of the format.
- FM2 pad characters use the fixed on-disk order `R L D U T S B A`, which is the reverse of Nestlin's internal bit order. The mapping is explicit rather than implied by bitmap order.
- FM2 `romChecksum` is Base64 of the raw MD5 over PRG then CHR, excluding the iNES header and optional trainer. PRG-RAM is excluded. This matches FCEUX interchange byte-for-byte.
- With `fourscore 1`, FM2 rows contain four gamepad columns in port order 1, 2, 3, 4. Without Four Score, each of the first two row columns is interpreted according to `port0` and `port1`: empty for no device, pad text for a gamepad, or `x y button bogo zaphit` for a Zapper.
- Zapper `button`, `bogo`, and `zaphit` values are preserved bit-for-bit for interchange. Playback treats `bogo` as the trigger-persistence state, as FCEUX does. Nestlin recomputes light detection from the movie aim point and its own rendered frame because `zaphit` is FCEUX-internal timing state rather than portable input; the off-screen/miss button bit suppresses light even over a bright pixel.
- Unsupported nonzero input-device codes are rejected when playback configures ports rather than being silently treated as gamepads. `port2` expansion data is currently empty in text FM2 rows.
- The optional FM2 `savestate` header is Base64 of a Nestlin `.nstl` snapshot. Reusing the established FM2 key keeps one-file anchored repros portable within Nestlin, but the payload is explicitly not FCEUX-compatible. The header is omitted for cold-boot movies.
- A savestate anchor is captured without RetroAchievements progress because achievement runtime state is not part of core emulation determinism. Playback loads the anchor after cartridge/mapper initialisation and before configuring movie input devices or applying row zero.
- Row N is the input visible during frame N. Input is latched once per frame before that frame is emulated; removing within-frame input jitter is what makes replay deterministic. When an anchor is captured mid-frame, row zero applies at that exact resumed point and the first replay step runs only until the next natural frame completion, matching the partial frame that recording observed.
- Hard reset dominates soft reset when both command bits appear. FDS/VS/NMI command bits are preserved on disk but do not affect plain NES replay yet.
- The service-runtime reset hook runs after the CPU reset so RetroAchievements runtime progress follows the same reset timeline. Headless/test callers may omit that hook.

### Live recording and playback

- Live recording captures the button value frozen for the frame that just ended, then commits pending keyboard input for the next frame. Headless recording is the degenerate case where pending input does not change mid-frame.
- Live playback primes row zero immediately, then advances rows from the natural PPU frame boundary with throttling still enabled. Headless replay advances rows through a deterministic frame-stepping seam with throttling removed.
- Playback is finished only after the last frame has run, not when the row list is first exhausted. Priming a one-row movie must not immediately mark completion.
- Hooks installed by recorder/player sessions are detached at session end. The application owns visual state such as PLAY/REC indicators. Ending playback clears rewind history captured while temporary movie input devices were installed; those states belong to the movie timeline and must not re-enter normal play after the original devices are restored. Live playback also restores the pre-movie battery-backed cartridge RAM at stop so a deterministic movie cannot overwrite the player's save data.
- The frame-end input latch runs after render observers have seen the completed frame, preserving the boundary between the frame just rendered and input for the next frame.

## Consequences

- Movie-related behaviour belongs in input/movie seams, not inside the pure shift-register hardware model.
- Replay tests should assert deterministic state and frame fingerprints rather than relying on wall-clock timing.
- Input-device additions must implement both the gameplay read protocol and the side-effect-free inspection contract.

## References

- `ZapperTest`, input-source and controller tests, FM2 round-trip/replay tests, ADR-0005, and issues #52, #123, #125, #168, #191, #209, and #219.
