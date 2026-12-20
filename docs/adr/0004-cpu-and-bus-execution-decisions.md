# ADR-0004: CPU and bus execution decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** The CPU core grew from direct opcode evaluation into a bus-cycle-shaped execution model while preserving a large body of timing regressions. Several invariants were previously recorded only in comments scattered across `Cpu.kt`, opcode classes, and DMA code.

## Decision

### Bus-cycle execution and cycle accounting

- CPU execution is modelled as resumable bus activity, not as an instruction that happens instantaneously on fetch. Instruction, interrupt, reset, stall, and OAM-DMA state are explicit state machines so save/load can resume them without inventing missing bus cycles.
- `Cpu.cycleCount` increments exactly once per `tick`, including paths that dispatch an interrupt, service DMA, or throw while executing a test ROM. The counter is part of observable timing: its parity affects future OAM-DMA alignment and its raw value feeds trace output.
- The 6502 RESET sequence occupies seven bus cycles. A power reset and a soft reset share the microcoded vector-fetch sequence, but they differ in how much machine state they clear. The program counter is not redirected synchronously; the first post-reset instruction fetch happens after the sequence completes.
- Dynamic page-cross cycles are discovered by the addressing mode and consumed once by the executing opcode. The shared page-cross flag is reset before each opcode so a bonus cycle cannot leak into a later non-indexed instruction.
- Stores do not add a page-cross cycle; indexed reads and compatible read-modify-write forms follow the real 6502 cycle table. The indirect JMP page-boundary wrap is hardware behaviour and is implemented deliberately.
- CPU dispatch covers all 256 opcode byte values because the 2A03 decodes every byte. Stable unofficial opcodes follow their documented NMOS 6502 operation. The analogue-unstable immediate forms use an explicit deterministic policy equivalent to the conventional magic constant `$FF`: XAA (`$8B`) computes `A = X AND #imm`, and LAX immediate (`$AB`) loads `#imm` into both A and X. A missing dispatch-table entry is a defect and throws rather than silently degrading to NOP; production code must not write undocumented-opcode discovery artifacts.

### Interrupts and stalls

- Interrupt producer/consumer semantics live behind `InterruptController` and are governed by ADR-0003. NMI precedence, the one-instruction NMI dispatch latency, idle-loop dispatch, and I-flag gating must not be re-implemented inside `Cpu`.
- `StallSource` is the only CPU back-channel exposed to the bus. Memory and DMA code may request a stall; they may not mutate CPU internals directly. DMC sample-buffer refill uses that path through `DmaPort` and `Memory`, charging a fixed four-cycle stall for each sample fetch. A refill requested when the next CPU microcycle is a write is not accepted and is retried on a later APU tick, so the stall cannot split consecutive write cycles. Writes belonging to an instruction suspended behind OAM DMA do not block the refill because they are not active bus cycles. A refill overlapping OAM DMA charges two cycles rather than four: the DMC read supersedes one OAM source read and forces one realignment cycle while the remaining halt and dummy cycles overlap the existing transfer. The generic stall state is resumable and suspends an in-flight instruction rather than dropping or restarting it.
- OAM DMA does not reset `OAMADDR`. Source bytes wrap through OAM according to the current address rather than restarting at byte zero.
- DMC and OAM DMA arbitration pauses only the OAM source-read half-cycle while a DMC read is in progress. OAM writes continue on their normal cadence, and the transfer resumes at the same byte index and phase when the DMC read clears.

### Save-state consequences

- CPU save state includes resumable instruction/interrupt/DMA/reset state in the versions that support it. Versions whose in-flight payload cannot be interpreted by the current state machine are rejected rather than partially restored.
- The 6502 B bit is push context, not persistent processor state. Software pushes (`PHP` and `BRK`) serialize bit 4 as set, interrupt pushes serialize it clear, and `PLP`/`RTI` do not make bit 4 a live flag. Save-state format v13 therefore stores only the architectural status byte; formats through v12 are read with their legacy one-byte break side channel and discard it after CPU-block alignment. Format v14 keeps that byte layout but marks the corrected indirect-opcode microsequences: v13-or-older saves with `$D3`/`$E3` already past the shared operand-fetch phase are rejected because their remaining in-flight state belongs to the legacy wrong addressing mode.

## Consequences

- CPU timing tests should assert bus cycles, ordering, and resumable state rather than treating opcode evaluation as an atomic convenience.
- Any change that moves cycle accounting out of the single per-tick increment invalidates trace comparisons and DMA alignment tests.
- Interrupt behaviour belongs in controller tests; CPU tests should use the controller seam rather than poking PPU latches across subsystem boundaries.

## References

- ADR-0003: interrupt-controller boundary and ordering rules.
- `GoldenLogTest`, `BigNoseHangTest`, `MemoryOamDmaTest`, issue #17, issue #88, issue #190, issue #228, issue #294, and issue #298.
