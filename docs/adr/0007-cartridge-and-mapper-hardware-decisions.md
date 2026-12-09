# ADR-0007: Cartridge and mapper hardware decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** Mapper implementations carry a large amount of board-specific hardware knowledge. Some of it is reference data, but several cross-board decisions determine how new mappers must be implemented and reviewed. These decisions were previously repeated in class comments across `gamepak/`.

## Decision

### Ownership and validation

- `GamePak` owns iNES/NES 2.0 header decoding, PRG/CHR storage, region evidence, mirroring evidence, and fail-fast validation. Malformed sizes or impossible header combinations are rejected before a mapper can consume them.
- A mapper owns bank selection, register decode, mapper IRQ state, expansion-audio channels, and mapper-local RAM. It does not own ROM acquisition, UI presentation, or save-file orchestration.
- `ChrMemory` owns CHR ROM/RAM storage and flat-window read/write branching according to ADR-0002. Mappers compute bank windows and offsets; they do not duplicate the ROM-versus-RAM storage branch.
- Mapper save-state blobs begin with a per-mapper format byte. A mismatch is rejected loudly rather than deserialising fields at wrong offsets.

### IRQ clocking

- A mapper clocks IRQ logic either from PPU A12 edges or from CPU cycles according to the board. Never both unless hardware documentation says so.
- A12-triggered logic requires the line to have been low for the hardware-qualified interval before a rising edge counts. Dummy PPU fetches are therefore load-bearing even when their data is unused.
- CPU-cycle IRQ mappers use the per-CPU-cycle mapper hook. The default hook is a no-op rather than a hidden second clock.
- Acknowledge semantics are board-specific. An IRQ acknowledge write is not equivalent to disabling the counter unless the board says so.

### Open bus, RAM enables, and power-on state

- Reads from disabled or unpopulated mapper RAM return the current CPU data-bus value where the hardware leaves the bus floating. Mappers that need this receive the bus value through the mapper interface; they do not invent a zero-filled RAM cell.
- Writes outside a mapper's decoded register window are ignored unless the board documents a mirror or bus-conflict behaviour.
- Power-on register state is part of compatibility. Several boards boot through the power-on bank or mirroring value before a game writes a register, so convenience initialisation must not replace evidence from the oracle.
- Battery-backed RAM is exposed only when the board actually has it. Returning a larger inherited buffer when a smaller chip-owned window exists would create incorrect `.sav` files.

### Hardware-reference implementation policy

- NESdev behaviour is the starting point; Mesen2 is the oracle for ambiguous cases; issue prose is intent rather than authoritative hardware evidence.
- When a commercial game depends on a quirk, the implementation prefers the hardware behaviour plus a regression test over a game-specific hack.
- Mapper register documentation may describe features that are not implemented yet. Missing hardware is tracked as an issue; silent acknowledgement of writes is not treated as implementation.
- Boards with submapper or address-pin variants decode those variants explicitly. The submapper nibble is not folded into the mapper number.
- Namco 108/DxROM boards are not full MMC3 clones. MMC3-only capabilities are masked or rejected according to the board rather than inherited blindly.
- Mapper 69/FME-7 IRQ enable bits are level-controlled rather than sticky. A pure acknowledge write can halt the counter until software re-enables it.
- Mapper 113/HES decodes the bits documented for that chip. The initial power-on bank is not a substitute for correct register decode.
- VRC2/VRC4/VRC6 variants share common silicon but differ in address-pin wiring and board features. Shared implementations isolate the pin decode rather than duplicating register behaviour.

### Expansion audio and nametable ownership

- Mapper expansion audio registers through the APU expansion-channel seam described in ADR-0006. Cartridge audio is mixed after the 2A03 DAC rather than inserted into the base nonlinear mixer.
- A mapper that owns CHR-as-nametable storage installs nametable read/write delegates. Nullable reads mean “not mine” and fall through to normal CIRAM mirroring; non-null reads are authoritative.
- Four-screen VRAM is cartridge hardware, not a mirroring-label convenience. When present, the PPU owns the extra backing RAM and save state preserves it.

## Consequences

- New mapper work starts with header decoding and real-game usage evidence, then implements the board-specific clock and register decode. A green unit test alone is insufficient evidence.
- Regression tests should assert bank movement, IRQ count/ordering, and structured state against Mesen2 where possible.
- A mapper that cannot yet implement a documented feature must fail loudly or have an explicit tracking issue. Silent no-ops propagate compatibility bugs.

## References

- `MAPPER_SUPPORT.md`, ADR-0002, `new-mapper` skill checklist, mapper regression suites, and issues #82, #105, #190, and #207.
