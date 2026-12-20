# ADR-0006: APU and audio-pipeline decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** Nestlin's audio pipeline combines hardware-channel timing, the 2A03 nonlinear mixer, cartridge expansion audio, and a host playback buffer. The rationale for several non-obvious choices was previously embedded in production comments.

## Decision

### Hardware channel behaviour

- Noise timer state is represented in APU cycles. Reloaded timer periods are halved on entry into the channel and the shift occurs on the same clock that decrements the counter to zero. This preserves the NESdev CPU-cycle spacing without an extra terminal-count cycle.
- Pulse sweep hardware continuously computes the target period even when the shift amount is zero. Upper-bound overflow muting is evaluated in the sweep; lower-bound ultrasonic silence remains a channel-output concern.
- Envelope and sweep state are not reset merely because a channel is disabled.
- Triangle output freezes at the current sequencer step when the length or linear counter stops the channel. It does not snap to zero or to a constant midpoint. Ultrasonic timer periods also keep the sequencer running; no constant-output shortcut is used.
- Step 3 of the frame sequencer is empty in 5-step mode. Firing quarter/half clocks there over-clocks envelopes and length counters.

### `$4015` and `$4017` semantics

- Reading `$4015` clears only the frame interrupt. It does not clear the DMC interrupt.
- Writing `$4015` acknowledges the DMC interrupt. This asymmetry is intentional hardware behaviour.
- Inspection reads use a side-effect-free path and must leave both interrupt flags pending.
- A `$4017` write defers the mode change and sequencer reset by three or four CPU cycles according to the APU get/put phase. The IRQ-inhibit acknowledgement is the only part that applies immediately.
- A deferred reset in 5-step mode emits an immediate quarter-plus-half clock on the reset tick; a 4-step reset is silent.
- Pending `$4017` writes are save-state data in format v12 onward. Earlier formats implicitly dropped an in-flight write and are loaded with that historical behaviour.

### Mixer and reproduction chain

- Base pulse output and triangle/noise/DMC output use the two nonlinear NESdev mixer equations. These equations model the 2A03 DAC closely enough that replacing them with a linear sum would be a hardware deviation. Production precomputes exact tables over the hardware-valid amplitude domains; out-of-range amplitudes restored from unchecked saved state fall back to the original expressions so their finite/clipped behavior is preserved.
- Mapper expansion channels expose a clocked `ExpansionAudioChannel` interface. Each chip owns its internal cadence because VRC6, Namco 163, VRC7, and Sunsoft 5B do not share a common clocking shape.
- Expansion audio is summed linearly after the nonlinear 2A03 mix. Real cartridges combined their audio after the 2A03 DAC; VRC6's DAC is documented as linear.
- Expansion gain is deliberately conservative: one full-scale expansion channel sits near one pulse channel's headroom, leaving room before 16-bit clipping when multiple expansion voices are active.
- Digitally mixed audio passes through a post-DAC analog approximation of the NES RC chain: roughly 90 Hz high-pass, 440 Hz high-pass, and 14 kHz low-pass. First-order IIR coefficients use the bilinear transform and share one central sample-rate constant with the output buffer.
- Analog-filter state is reproduction state, not machine state. It resets on power/ROM swap so capacitor charge does not bleed across games, but it is deliberately not part of save-state load.

### Host buffering and playback concerns

- Host playback owns reusable input/output arrays. `Apu.getAudioSamples(output)` returns the valid prefix drained under one ring lock; consumers must not inspect beyond that prefix.
- The audio ring supports arbitrary capacities rather than requiring powers of two. Overflow drops the oldest sample.
- Rewind mutes newly mixed samples while scrubbing. Re-rendered frames must not push forward-sounding audio into the output buffer; residual audio drains to silence and the consumer simply underruns.
- Output mute is transient playback state and is not serialized.
- Benchmark health instrumentation wraps the APU poll from outside. Benchmarks and telemetry do not become fields or responsibilities of the hardware model.

## Consequences

- Audio optimisations must preserve allocation discipline in the hot path and must not move host buffer ownership into the hardware model.
- Changes to channel timing need cycle-count tests, not only listening tests.
- Save-format changes are governed by ADR-0008; representation changes with unchanged byte layout do not automatically require a format-version bump.

## References

- `TriangleUltrasonicTest`, `TrianglePhaseRetentionTest`, frame-counter and noise regressions for issues #230, #295, #296, and #297; expansion-audio issue #50; analog-filter issue #229; rewind issue #52.
