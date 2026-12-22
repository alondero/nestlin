# Architecture

This page is for contributors and coding agents who need the current ownership map before changing emulator code. It is a map of ownership, not a promise that every class name will remain unchanged. When a boundary changes, update this file and the relevant ADR in the same change.

## Runtime flow

```text
ROM path
  -> file loader (.nes / .7z)
  -> GamePak + Header + mapper
  -> Nestlin / EmulatorSession
  -> RunLoop
  -> CPU cycles
       -> Memory (CPU bus)
            -> PPU registers / APU registers / controller / mapper
       -> PPU ticks and renders frames
       -> APU ticks and mixes samples
       -> mapper IRQ or audio hooks
  -> JavaFX UI or headless CLI
```

`Nestlin` owns orchestration and the emulation seam. `session/` owns loaded-ROM identity, timing, run-loop lifecycle, rewind, and optional RetroAchievements coordination. `RunLoop` owns wall-clock pacing; CPU, PPU, APU, and mapper code must not invent a second pacing loop.

`Nestlin.advance` is the production entry point. It uses `BatchedCore` to run whole instructions and bring the PPU, APU and mapper up to date only at cycles where they can be observed. `Nestlin.stepCpuCycle` is the cycle-stepped reference core; `BatchedCore` hands over to it for anything it does not model, and the two must stay bit-identical. See [ADR-0014](adr/0014-batched-execution-core.md).

## Subsystem ownership

| Area | Package/files | Owns | Does not own |
| --- | --- | --- | --- |
| CPU | `cpu/` | 6502 registers, opcodes, addressing, interrupt consumption | PPU timing policy or UI state |
| CPU bus | `Memory.kt` | `$0000-$FFFF` dispatch, RAM, PPU/APU/controller/mapper routing, DMA requests | Mapper bank policy |
| Cheats | `cheat/` | Code validation/decoding and session read substitutions indexed by CPU address | ROM/RAM storage, I/O writes, save-state data |
| PPU | `ppu/` | 2C02 timing, VRAM/OAM/palette, rendering, NMI source | CPU instruction dispatch |
| APU | `apu/`, `Apu.kt` | Five base channels, frame counter, mixer, resampler | Host-device lifecycle |
| Cartridge | `gamepak/` | iNES/NES 2.0 parsing, PRG/CHR storage, mirroring, mapper registers and IRQ/audio hooks | ROM acquisition or UI presentation |
| Input | `input/`, `Controller.kt` | Input sources/devices and the pending-input snapshot contract | Movie file/session policy |
| Movie | `movie/` | FM2 parsing, recording, playback, and the mutable pending-buffer implementation | Input device ownership |
| Session | `session/`, `rewind/` | Loaded ROM identity, region config, lifecycle, rewind, optional RA service | Core hardware behavior |
| UI | `ui/` | JavaFX windows, controls, menus, screenshots, save-state actions | Direct subsystem internals; use public seams |
| Headless tools | `cli/` and Gradle tasks | Replay, boot smoke, divergence, native smoke, benchmarks | GUI startup |

## State and threading rules

- CPU, PPU, APU, mapper, controller, and session state must have explicit save/load ownership. `SaveState` orchestrates serialization; callers should not reach into a subsystem's private fields.
- Host playback owns reusable input/output arrays. `Apu.getAudioSamples(output)` returns the valid prefix drained under one ring lock; unused storage is untouched. Consumer storage derives from `AudioBuffer.capacity`, the actual backing-array size. The ring preserves arbitrary capacities and drops the oldest sample on overflow. `AudioResampler.push(samples, count)` consumes only that prefix; its interpolation phase and overflow behavior remain unchanged.
- Base APU mixing uses exact pulse and triangle/noise/DMC lookup tables for hardware-valid amplitudes. Out-of-range amplitudes restored from unchecked saved state fall back to the original division formulas, preserving their finite/clipped output. Expansion gain, analog filter history, clipping and sample accumulation remain in the APU; host buffers remain outside saved machine state.
- The emulation thread is the owner of live machine mutation. UI actions that save or load state must use the pause/coordination path in `Application.kt`.
- UI frame handoff uses `RgbFrameBuffer` triple-buffer ownership: one producer write buffer, one newest complete buffer, and one consumer/display buffer. The emulation thread converts into its owned buffer without holding the role lock; JavaFX swaps roles only to acquire a newly published frame and uploads outside that lock. Screenshots and save-state thumbnails copy the newest complete frame. Buffers must never be retained beyond their owned role or reused while a delayed consumer reads them.
- `peek` is side-effect-free and is used by inspection tools. `poke` is a real write with intentionally blacklisted dangerous operations such as OAM DMA and controller strobe. Zapper inspection reads an emulation-thread frame-completion brightness snapshot rather than live PPU state.
- Cheat substitution wraps real CPU-bus reads after RAM/mapper dispatch and before the data-bus latch and observer update. Comparisons use the original byte; RAM mirrors share a substitution. Inspection peeks bypass cheats. `Nestlin.setCheats` changes configuration while emulation is stopped and clears rewind history; game loads/unload clear codes, and reset preserves them. See [the cheat guide](CHEATS.md) for formats and lifetime.
- `InterruptController` is the seam between PPU/APU/mapper interrupt producers and the CPU consumer. Preserve NMI latency, NMI-over-IRQ ordering, and I-flag gating when changing it.
- A mapper clocks IRQ logic either from PPU A12 edges or CPU cycles, according to the board. Do not add both clocks without a hardware reason and a regression test.
- PPU sprite scratch storage has three independent sets of eight reusable slots: evaluation snapshots, fetched sprites for the next row, and active sprites for the current row. Evaluation copies all OAM fields; later OAM writes cannot change selected sprites. Active/next arrays swap only at a scanline boundary. Counts determine which slots are live, including after save-state loading; serialization retains the existing count-prefixed fields and order. Storage reuse must preserve every real and dummy bus fetch at its original dot.

## Test seams

The preferred evidence order is:

1. Pure unit or component tests for arithmetic, register decode, and state transitions.
2. Hook-based behavior assertions for cycle-sensitive interactions.
3. Mesen2 structured state comparisons for real-game behavior.
4. Pixel captures only when the visual output itself is the contract.

The full policy and test-lane commands are in [`TESTING_STRATEGY.md`](TESTING_STRATEGY.md). Mapper-specific workflow is in [`MAPPER_SUPPORT.md`](../MAPPER_SUPPORT.md) and `.claude/skills/new-mapper/SKILL.md`.

## Durable decisions

Use an ADR for an ownership or interface decision that affects multiple subsystems. Existing examples include memory-editor refresh, CHR memory ownership, interrupt-controller boundaries, grouped emulator hardware decisions, and the comment-free source policy in [`docs/adr/`](adr/).
