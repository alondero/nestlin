# ADR-0014: Batched execution core

**Status:** Accepted
**Date:** 2026-12-22
**Context:** `Nestlin.stepCpuCycle` ticks the PPU for every dot and the APU, mapper and CPU for every CPU cycle. Most of those ticks cannot be observed by the program, and their fixed cost limited full-core speed to a few hundred frames per second.

## Decision

- `Nestlin.advance` runs `BatchedCore`, which executes whole official 6502 instructions and catches the PPU, APU and mapper up only when their state is about to be observed or changed. `stepCpuCycle` stays unchanged as the reference core.
- Equality is bit-exact: at any cycle where `advance` returns, the save state, published frame and audio samples equal those of the reference core after the same number of cycles. A speed-up that breaks this is a defect.
- A batch ends no later than the next predicted event: vblank, frame end, DMC fetch, APU frame IRQ or MMC3 counter IRQ. Any register access that catches a producer up must re-sample every interrupt line that producer can raise.
- `BatchedCore` hands over to the reference core for frame end, DMC DMA, interrupt entry, BRK, unofficial opcodes, `$4014`/`$4015` stores, read-modify-write on I/O registers, code outside RAM and `$8000-$FFF0`, active cheats, bus observers and tracing.
- The `$4014` store itself runs on the reference core. `BatchedCore` then completes the whole 513- or 514-cycle transfer in one step when nothing can observe it part-way: the source page is RAM or PRG ROM, no DMC fetch or frame end falls inside it, and the PPU is either not rendering or stays inside vblank. Otherwise the reference core runs the whole transfer.
- Input devices are normally independent of the PPU, so `$4016`/`$4017` reads do not catch it up. A device whose `read` depends on PPU state must set `InputDevice.readObservesPpu`. The port 2 Zapper does, because it samples the live beam position and frame.
- A mapper opts in by returning `BankWindows` from `Mapper.bankWindows()`. The default is `null`, which keeps the whole game on the reference core. Opt in only when PRG and CHR reads are pure functions of the bank registers. A subclass must not inherit the opt-in by accident; `Mapper4` checks its exact class.
- Loops that repeat without changing CPU, RAM or device state are skipped to the next event. Any write that changes a byte, or any device read with a side effect, disqualifies the loop.
- `advance` may finish the instruction in progress and so return a few cycles more than requested. Callers must use the returned count. `RunLoop` carries the excess into the next pacing chunk.
- `EmulatorConfig.batchedExecution = false` selects the reference core everywhere. It is a developer and support switch with no UI control, so the user guide does not list it.

## Consequences

- Timing changes to the CPU, PPU, APU or an opted-in mapper must be made in both paths. `BatchedCoreDifferentialTest` compares them with random programs, mappers, regions and cycle budgets; `BankWindowsTest` compares bank windows with `cpuRead` and `ppuRead`.
- Pausing, stopping and starting rewind take effect between `RunLoop` chunks of at most 1,789 cycles, about 1 ms of emulated time, rather than between cycles.
- Equality with the reference core says nothing about hardware accuracy. Mesen2 comparisons and accuracy ROMs remain the evidence for that.

## References

- [Performance audit](../PERFORMANCE.md#batched-core).
- ADR-0004, ADR-0005 and ADR-0006 for the timing rules both paths implement.
