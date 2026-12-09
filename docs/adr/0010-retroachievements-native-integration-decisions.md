# ADR-0010: RetroAchievements native-integration decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** RetroAchievements is an optional capability implemented through vendored rcheevos, a small C façade, JNA, and Kotlin session services. The threading, ownership, versioning, and failure policies were previously encoded in comments across the façade and build scripts.

## Decision

### Boundary shape

- Production Kotlin talks to `RetroAchievementsService`, not to rcheevos, JNA, native pointers, or HTTP implementation details.
- The native boundary is a flat C ABI in `ra_facade.h`. The façade owns `rc_client_t*`, native buffers, queued events, login outcomes, achievement-list allocations, and memory-reader closure state.
- Native handles are opaque integers to Kotlin. No rcheevos pointer or native struct crosses the JVM boundary.
- Strings and byte arrays crossing the ABI are copied. The JNA side copies anything it retains beyond the call; the façade copies anything it stores or enqueues.
- Only `ra_facade.c` includes rcheevos headers. This confines upstream API drift and prevents rcheevos types from becoming Nestlin's public shape.

### Capability and identity policy

- RetroAchievements is optional. A missing compiler, missing native library, corrupt library, missing release asset, or network failure never prevents JVM builds/tests or emulator startup.
- Softcore mode is forced immediately after client creation. Nestlin does not participate in hardcore mode.
- The manifest pins an ABI/behaviour version, not just a file presence. A library with the same struct shapes but older queue/login semantics must be rejected.
- Nestlin uses the official achievement server's documented image path shape rather than depending on whichever host constant a vendored rcheevos fork happened to compile in.
- Passwords and tokens are never logged. User-facing server errors may be surfaced through sign-in state, but diagnostic output is redacted.

### Threading and re-entrancy

- Two JVM-side thread classes call into the façade: the emulation thread drives evaluation, event polling, preparation, and unloading; the HTTP bridge thread drains requests and completes them.
- The façade has its own lock for façade-owned queues and login outcome. rcheevos has its own client-state lock.
- The façade lock is never held while calling into rcheevos because rcheevos re-enters façade callbacks from inside those calls.
- The memory reader runs synchronously on the evaluation thread and must not call back into façade functions.
- HTTP completion callbacks can raise events and settle logins. Every enqueued request must be completed exactly once, including client-error paths, so rcheevos can release request bookkeeping and single-flight guards.

### HTTP and login state

- rcheevos server calls are copied into a façade-owned queue and executed by the Kotlin bridge with Java's HTTP client. Requests that cannot be queued or copied fail explicitly rather than being truncated.
- Login is single-flight. A second attempt while one is pending is rejected. Logout does not forge completion of a pending attempt; the pending attempt settles as aborted or with its real server outcome.
- Login outcomes are consumed through a take operation so a stale result cannot be reported twice.
- Password input is copied only long enough to enqueue the request and is not persisted by the façade.

### Lifetime and teardown

- Destroy is idempotent. The façade keeps a registry of live handles so a second destroy can return without dereferencing freed memory.
- Teardown unloads the game first, completes bounded in-flight HTTP requests while the client is still alive, then destroys the client and owned buffers.
- The Kotlin HTTP bridge stops before destroy. Nothing may race the final native teardown.
- A local rcheevos patch makes unloading a never-prepared bare client safe. That divergence is documented in `native/rcheevos/NOTICE` and is a candidate for upstreaming rather than silent permanent fork maintenance.
- Achievement-list allocations are owned by the façade and are freed explicitly or during unload/destroy.

### Load and evaluation semantics

- Game identification/load states that are still identifying or starting are transient; ready, failed, aborted, and idle are terminal for preparation purposes.
- The memory reader is installed before game preparation completes so the first evaluation does not observe zero-filled memory.
- Runtime progress serialization is opaque to Nestlin. Corrupt or rejected restore data resets the runtime rather than partially applying it.
- Pending events are discarded on unload/shutdown so a previous game cannot leak unlocks or challenge events into the next game.

### Packaging and build policy

- `buildNative` is opt-in and skips cleanly when no C compiler exists. Native contract tests are tagged and do not run in the default JVM test lane.
- Copying or downloading a native library is not wired into the default test path. Release packaging chains the native build/copy/manifest tasks explicitly.
- Downloading a prebuilt library is best-effort. Failure produces a warning and a JAR without the native capability, not a broken build.
- Gradle task dependencies are explicit because Gradle 8.5 validates implicit dependencies when one task consumes files produced by another.
- CMake builds vendored rcheevos as a hidden-symbol static library and only the façade as a shared library. The stable output name follows JNA platform mapping, `RC_CLIENT_SUPPORTS_HASH` is compiled in consistently, Windows links `ws2_32`, POSIX builds link the socket/thread support rcheevos expects, and release builds optimise rather than carry debug overhead.

## Consequences

- Native contract tests must exercise lifetime, version rejection, hashing, mock login, memory reads, events, progress, and callback teardown without network access.
- Any ABI addition needs ownership, copying, threading, and teardown semantics in the same change.
- Vendored-upstream patches should be small, documented in `NOTICE`, and tracked for upstreaming or removal.

## References

- `RA_INTEGRATION.md`, `native/README.md`, `native/rcheevos/NOTICE`, native smoke and benchmark commands, and issues #267 through #273 and #288.
