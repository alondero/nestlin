# ADR-0005: PPU rendering, timing, and open-bus decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** PPU correctness depends on interactions between raster timing, internal scroll registers, sprite fetch ordering, palette behaviour, and CPU-visible open bus. These decisions were previously distributed across large comments in the PPU implementation.

## Decision

### Raster timing and scroll state

- NTSC uses 262 scanlines with pre-render at scanline 261; PAL uses 312 with pre-render at scanline 311. Vblank begins at scanline 241 dot 1 in both regions.
- One scheduler call is one PPU clock. Normal scanlines wrap as part of dot 340 rather than spending an additional boundary-only call. The rendered odd-frame NTSC short line is preserved.
- Horizontal scroll copy (`v` from `t`) occurs at NES dot 257, represented as Nestlin cycle 256. It must not move back to cycle 0: writes during the sprite-fetch window belong to the next scanline, not the current one.
- `preloadFirstTwoTiles` substitutes for the hardware 321-336 background fetches. Because that preload reads from `v` at the start of the next line, horizontal position must not increment during the 320-335 fetch window. Reintroducing that increment shifts background output sixteen pixels left and re-creates the SMB3 `ORLD 1` regression.

### Visible output when rendering is disabled

- When rendering is disabled on a visible scanline, the PPU still scans out one pixel per dot. The colour is normally the universal backdrop at `$3F00`; if the current VRAM address points into palette space, the addressed palette entry is emitted instead (the hardware background-palette hack).
- This applies even when the rendering-disabled period covers only part of a frame. Leaving old pixels in place produces persistent horizontal bands that real hardware does not produce.

### Sprite pipeline

- Sprite scratch storage has three independent sets of eight reusable slots: evaluation-time OAM snapshots, fetched sprites for the next row, and active sprites for the current row. Counts determine which slots are live; stale data in unused slots is never meaningful.
- Evaluation copies all OAM fields at evaluation time. Later writes to primary OAM cannot alter sprites already selected for the row.
- Evaluation rotates through OAM starting at the current `OAMADDR`, matching hardware sprite-cycling behaviour. Active and next arrays swap only at a scanline boundary.
- Empty sprite slots still perform the canonical dummy pattern fetch so A12 edges remain visible to mappers. In 8x16 mode the tile index bit selects the pattern table.
- The documented greater-than-eight-sprites overflow case is modelled, but the hardware's cycle-by-cycle diagonal-OAM false-positive/negative quirk is intentionally not modelled until a per-dot evaluation machine exists.

### Frame ownership and light sensing

- The PPU uses two frame buffers. It writes only the live buffer; listeners receive the just-completed buffer after the swap and may retain it without tearing. The latest completed frame is published through a volatile reference for readers outside the listener callback.
- The Zapper samples the live in-progress frame, not the previously published frame. A row counts as lit only after the beam has drawn it in the current frame; otherwise stale pixels from the previous frame would masquerade as light during blank-then-flash hit detection.
- Frame-completion listeners are multicast and run in registration order. The input latch hook must run after rendering observers have seen the frame that just ended.

### CPU-visible register and memory behaviour

- PPU registers share one internal CPU-visible data bus. CPU writes drive their byte onto that bus. Reads of write-only registers return the latched bus value rather than a shadow of the register. Readable-register reads drive their returned byte onto the bus. Bus-capacitor decay is not currently modelled.
- `$2002` combines status bits 5-7 with open-bus bits 0-4. Reading it acknowledges the NMI latch, clears vblank and the write toggle, and drives the combined byte onto the bus.
- The vblank status bit and CPU-visible NMI latch are two views of the same hardware flag. Both clear at pre-render dot 1 and on `$2002` read. Clearing only one allows a stale latch to trigger a spurious NMI when generation is later enabled.
- Palette RAM is 6-bit. Writes drop bits 6-7. Palette reads are unbuffered, combine the 6-bit entry with open-bus bits 6-7, refill the normal read buffer from the nametable byte underneath the palette mirror, and drive the combined byte onto the bus.
- Inspection `peek` operations are side-effect-free: they do not clear vblank/NMI, do not advance the write toggle or VRAM address, and do not mutate open bus.

## Consequences

- Timing changes need evidence from structured state or cycle-sensitive regression tests; pixel output alone cannot explain these invariants.
- A performance optimisation that reuses or reallocates frame buffers must preserve the ownership handoff and the live-frame Zapper contract.
- Mapper IRQ behaviour may depend on dummy sprite fetches and exact A12 timing, so removing “unused” fetches is not a safe simplification.

## References

- `PpuBackgroundScrollAlignmentTest`, `PpuForcedBlankBackdropTest`, `PpuDataReadBufferTest`, `BigNoseHangTest`, issues #82, #123, #168, #227, #292, and #293.
