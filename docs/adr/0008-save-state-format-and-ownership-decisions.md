# ADR-0008: Save-state format and ownership decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** The `.nstl` format is a compatibility contract across emulator versions. Its evolution and ownership rules were previously documented as a very large comment at the top of `SaveState.kt`.

## Decision

### Ownership

- `SaveState` orchestrates the file envelope and ordering. CPU, PPU, APU, controller, memory, interrupt controller, and mapper implementations each own the meaning of their own block.
- Orchestration code never reaches into subsystem internals to invent a serialized field. A subsystem that has resumable or user-visible state must expose it through its own save/load implementation.
- Host-only playback state, benchmark telemetry, UI state, and analog reproduction filters are not machine state unless the emulated program can observe them.

### File envelope

The file uses big-endian fields in this order:

1. four-byte `NSTL` magic;
2. integer format version;
3. ROM CRC32 and mapper identifier, both validated before loading;
4. CPU block;
5. interrupt-controller block;
6. 2 KiB internal RAM;
7. PPU block;
8. APU block;
9. two length-prefixed controller-port device identifiers;
10. controller blocks;
11. length-prefixed mapper blob; and
12. length-prefixed RetroAchievements runtime-progress trailer.

The mapper blob's first byte is a mapper-local format version. Length-prefixing lets readers detect corruption and gives future mapper revisions a bounded skip/compatibility surface.

### Version history that affects loading

- Version 2 added the per-mapper format byte.
- Version 3 added the CPU NMI latch. Version 3 is outside the currently supported read window.
- Version 4 moved that latch into the interrupt-controller block. Version 4 is the lower bound of the supported window.
- Version 5 added controller-port device identifiers. Files without the block default both ports to standard gamepads.
- Version 6 added optional four-screen nametable bytes inside the PPU block. Non-four-screen files remain byte-compatible with earlier layout.
- Version 7 appended the RetroAchievements runtime-progress trailer.
- Version 8 extended the CPU block with cycle and resumable execution state.
- Version 9 replaced the version-8 instruction journal with fixed primitive CPU latches. Version-8 in-flight instruction payloads are rejected rather than reinterpreted.
- Version 10 appended in-flight reset-sequence state while leaving version-9 states as an exact prefix.
- Version 11 appended the PPU open-bus latch. Older files load with the cold-boot value zero.
- Version 12 appended optional pending-`$4017`-write state. Older files load with no pending write, matching what those formats implicitly represented.

### RetroAchievements progress trailer

- The trailer is opaque runtime data supplied by a capture callback. Nestlin does not interpret it.
- Length zero means no active runtime. Null, empty, corrupt, or over-limit data all mean “reset the runtime to its post-prepare baseline” on load.
- Runtime progress must never leak from the abandoned timeline into a loaded timeline. Rewind and load-state both follow that rule.
- The hard parse cap is 1 MiB. Real runtime payloads are far smaller; the cap prevents a corrupt length from causing a huge allocation or native call.

### Compatibility policy

- Breaking layout changes bump the integer version. The supported window is explicit rather than accidental.
- Corruption, unsupported versions, wrong ROM CRC, wrong mapper, or mapper-local format mismatch raise `IncompatibleSaveStateException`. There is no partial or best-effort machine restore.
- New optional trailing state should be gated by version so older supported files retain their previous meaning. New state should not be silently read from bytes that older writers never produced.
- A representation change whose byte layout is unchanged does not automatically require a version bump when the old bytes still have a well-defined meaning. The noise timer's APU-cycle representation is the canonical example.

## Consequences

- Every save/load change needs a round-trip test plus an explicit compatibility decision for older supported versions.
- Rewind uses the same serialization contract, so performance optimisations must not weaken the state ownership boundaries.
- A corrupt or hostile file can fail loudly, but must not corrupt live machine state or allocate unbounded memory before validation.

## References

- `SaveStateProgressTest`, mapper save-state tests, and issues #52, #88, #100, #105, #190, #271, #292, #297, and #298.
