# Development guide

This page is for contributors and maintainers setting up a checkout, changing emulator code, or validating a release-related change.

## Prerequisites

- JDK 21.
- Gradle wrapper support; use `gradlew.bat` on Windows and `./gradlew` on Unix-like shells.
- Python 3 for ROM inspection and documentation linting.
- Optional Mesen2 installation and external test ROMs for oracle comparisons. Do not commit commercial ROMs.
- Optional C compiler for the native RetroAchievements façade.

The machine-specific paths and environment variables belong in the ignored `CLAUDE.local.md`. Keep repository-wide behavior in tracked documentation instead.

## First checkout

```bash
git clone <repository-url>
cd nestlin
./gradlew test
python tools/docs_lint.py
```

Install the repository hooks once if you want documentation checks before commits:

```bash
./tools/install-hooks.sh
```

PowerShell users can run `tools/install-hooks.ps1`. The hook only blocks a commit when staged documentation/configuration files fail the same linter used by CI.

## Build and test commands

| Command | Purpose | Needs external assets |
| --- | --- | --- |
| `./gradlew build` | Compile and run the hermetic suite, documentation lint and isolated allocation checks. | No Mesen2 or external ROM. |
| `./gradlew test` | Fast JUnit lane; excludes `mesen`, `externalRom`, `nativeRa`, and `performance` tags. | No. |
| `./gradlew testPerformance` | Run warmed full-core, sprite-scratch, frame-conversion and audio-drain allocation budgets in a separate JVM; CI runs this lane with strict task warnings. Also required by `check`/`build`. | No. |
| `./gradlew coreBench [-Pframes=600] [-Pwarmup=300]` | Report full-core frame latency, allocated bytes and state/frame/audio hashes, plus PPU-only sprite latency/allocation. | No; uses the bundled fixture. |
| `./gradlew romBench -Prom=<file-or-directory> [-Pframes=1200] [-Pwarmup=1200]` | Measure whole-frame latency per ROM, one JVM each, with scripted input. | Optional ROMs; defaults to the bundled `nestest.nes`. See the [homebrew catalogue](PERFORMANCE.md#homebrew-benchmark-roms). |
| `./gradlew romVerify -Prom=<file-or-directory> -Pgolden=<file> [-Pframes=600] [-Pregion=PAL]` | Record SHA-256 fingerprints of every frame, every audio sample and periodic save states, or compare against a recorded file. Record on the base commit, compare on the change. | As above. |
| `./gradlew uiFrameBench [-Pframes=600] [-Pwarmup=120]` | Compare the old locked frame pipeline with the triple-buffered pipeline using real JavaFX `WritableImage` uploads; reports producer time, allocation, FX upload time and delivery latency. The default 600 measured frames cover a full NTSC-producer/JavaFX-pulse phase cycle, followed by 60 idle pulses that expose repeated no-new-frame uploads. | A desktop display server. |
| `./gradlew opcodeBench [-Psamples=600] [-Pwarmup=300]` | Compare map/indexed opcode lookup, measure nestest CPU time/allocation, and print state/bus/frame/audio hashes. | No; uses the bundled ROM and trace. |
| `./gradlew audioBench` | Measure ring write/drain CPU and elapsed time, drain allocation, formula/table mixer cost and PCM/state fingerprints. | No. |
| `./gradlew audioDeviceBench [-PaudioSeconds=30] [-PaudioStallMs=0]` | Play a paced full-core fixture through Java Sound and count device underflow events. A 300 ms stall calibrates event reporting. | A working audio output; this plays sound. |
| `./gradlew testMesenComparison` | Run Mesen2-tagged structured comparisons. | Mesen2 and configured ROMs where a test requires them. |
| `./gradlew testNativeRa` | Run the native RA contract tests. | Local C-built native library. |
| `./gradlew docsLint` | Validate documentation links and structure. | Python 3. |
| `./gradlew bootcheck -Prom=<rom>` | Oracle-free real-ROM boot smoke. | A legally obtained ROM. |
| `./gradlew diverge -Prom=<rom> -Pframe=120` | Compare Nestlin and Mesen2 at a selected frame. | Mesen2 and ROM. |
| `./gradlew verifyTestEnv` | Print resolved Mesen2, ROM, and strict-mode settings. | No; it reports what is missing. |
| `./gradlew shadowJar` | Build the runnable fat JAR. | Optional native RA asset. |
| `./gradlew buildNative` | Build the native RA façade. | A supported C compiler. |
| `./gradlew validateTaskGraph` | Asserts the native RA packaging DAG (`:jar`, `:test`, `:shadowJar`, `:coreBench` and other verification consumers → `:writeNativeRaManifest` / `:copyNativeRa`) is wired at configuration time. Issues #312 and #330. | No. |
| `./gradlew build shadowJar --dry-run --warning-mode=fail` | Resolves the full `build` + `shadowJar` DAG without executing actions; surfaces Gradle 8.5+ implicit-dependency warnings as build failures. Issue #312. | No. |

The headless JAR commands and exit codes are documented in [`USER_GUIDE.md`](USER_GUIDE.md) and [`TROUBLESHOOTING.md`](TROUBLESHOOTING.md). Do not copy machine-local absolute paths into tracked docs.

## Source layout

The package map is maintained in [`ARCHITECTURE.md`](ARCHITECTURE.md). The shortest useful route for a change is usually:

1. Find the owning subsystem and its public seam.
2. Read the focused tests before changing production code.
3. Add a failing regression test for a bug.
4. Run the smallest relevant lane, then the full fast suite.
5. Update user/developer documentation if behavior, commands, compatibility, or invariants changed.

## Mapper workflow

Before mapper code, inspect the ROM header:

```bash
python tools/rom_info.py info path/to/game.nes
```

Then follow the checklist in `.claude/skills/new-mapper/SKILL.md` and update [`MAPPER_SUPPORT.md`](../MAPPER_SUPPORT.md). A mapper change is not complete until it has unit coverage, a real-game boot signal, and either Mesen2 comparison evidence or an explicit documented limitation.

## Test lanes and false-green prevention

The default suite intentionally excludes tests that require unavailable external tools. A green `test` result therefore does not prove that a real game boots. Use `verifyTestEnv`, `bootcheck`, and `testMesenComparison` when the change touches a mapper, timing, rendering, or input path. Never replace an unavailable oracle with a silent `assumeTrue` skip.

Tests use `TestRomBuilder`; do not hand-roll new 16-byte iNES headers. Prefer state diffs over pixel diffs. See [`TESTING_STRATEGY.md`](TESTING_STRATEGY.md) for the detailed rules and lint-enforced anti-patterns.

For performance work, use [`coreBench` and the measured audit](PERFORMANCE.md).
The `performance` lane runs separately so earlier functional-test call sites do
not alter the measured JIT profile. It asserts allocations rather than frame
latency; wall-clock results remain a manual measurement. The benchmark prints
median/p95/p99/maximum frame times, bytes per frame when supported, and SHA-256
fingerprints. It uses Gradle's normal success/failure exit status and does not
enforce a latency threshold.
For audio measurements and the distinction between empty polls and actual device
underflow, see [the audio pipeline measurements](PERFORMANCE.md#audio-pipeline-issue-324).

For CPU dispatch work, `opcodeBench` uses the bundled nestest instruction mix,
including unofficial operations. It compares lookup implementations in the same
JVM, then measures the production CPU one bus cycle at a time. Run it on both the
baseline and candidate to compare CPU execution and correctness fingerprints;
see [`PERFORMANCE.md`](PERFORMANCE.md) for the measurement contract and limits.

The PPU-only sprite scenarios step the same sparse-sprite fixture without CPU/APU
or rewind work. They include frame-completion housekeeping in their allocation
totals. `SpriteScratchAllocationTest` checks NTSC/PAL and 8x8/8x16 sprites against
a 1 KiB/frame PPU budget after warm-up. `PpuSpriteScratchTest` separately pins
serialized state, bus reads, A12 edges, per-dot status and RGB output against the
original implementation, and checks mid-scanline save/load into reused buffers.

## Documentation workflow

Documentation is part of the change, not release cleanup:

- User-visible behavior: update `docs/USER_GUIDE.md` or `docs/TROUBLESHOOTING.md`.
- Compatibility: update `MAPPER_SUPPORT.md` with the mapper, game/dump identity, region, test evidence, and known limits.
- Architecture or invariants: update `docs/ARCHITECTURE.md`, `CONTEXT.md`, or an ADR.
- Build/test/tooling: update this guide and the relevant command reference.
- Release/native behavior: update `docs/RELEASING.md`, `native/README.md`, or `RA_INTEGRATION.md`.
- Every new Markdown file must be linked from [`docs/README.md`](README.md) or the appropriate GitHub entry point.

Run `python tools/docs_lint.py` before opening a pull request. The linter checks local links, required documentation entry points, one H1 per document, and final newlines.

## Documentation tooling contract

The repository maintainer owns the following small, dependency-light checks and hooks:

| Tool | Input and output | Exit codes |
| --- | --- | --- |
| `tools/docs_lint.py` | Reads the current checkout; prints failures to stderr or a passing summary to stdout. Checks required docs, headings, newlines, local links/images, and mapper-dispatch consistency. | `0` pass, `1` validation failure. |
| `./gradlew docsLint` | Runs the same Python linter through Gradle. Honors the `PYTHON` environment variable. | Gradle's success/failure code; the linter's `0`/`1` is propagated. |
| `tools/install-hooks.sh` / `.ps1` | Configures `core.hooksPath=.githooks` for the current checkout and prints the installed path. | `0` installed, non-zero if Git configuration fails. |
| `.githooks/pre-commit` / `.ps1` | Reads staged Markdown/YAML file names and runs the documentation linter when relevant files are staged. | `0` no relevant changes or pass, `1` missing Python/lint failure. |
| `.githooks/commit-msg` / `.ps1` | Reads the commit-message file supplied by Git and validates the first line as a Conventional Commit. | `0` accepted, `1` rejected. |

Hooks are opt-in and must never be treated as a substitute for CI. The authoritative check is `.github/workflows/docs.yml` plus the `check` dependency on `docsLint`.

## Diagnostic and repository-maintenance tools

Because comments are banned in source and scripts, the operational contracts for these tools live here rather than in PowerShell comment-based help.

`tools/run-diag.ps1` runs one JUnit class or method with `--rerun-tasks`, then prints test status, failure details, `system-out`, and `system-err` extracted from `build/test-results/<task>/TEST-*.xml`. It exists because `--info` is too noisy, Gradle's up-to-date cache can hide output, and the rich console can inject null bytes that break text pipelines. Use `-TestClass <name>`, optionally `-Method <name>`, and `-Mesen` to target `testMesenComparison` instead of `test`. The process exits with Gradle's exit code, or `1` when no matching result XML exists.

`tools/sync-master.ps1` is the guarded checkout synchroniser. It fetches the configured remote, detects line-ending-only phantom diffs, stages those with `git add --renormalize .`, switches to the target branch when clean, fast-forwards with `git merge --ff-only`, and always prints stale-worktree age/dirty/unpushed state. It never hard-resets, stashes, commits, pushes, or mutates global Git configuration. Worktree removal happens only with explicit `-PruneWorktrees`, only for clean non-current worktrees with no unpushed commits; `-DryRun` performs no mutation. Returned statuses are `Synced`, `Renormalized`, `DirtyTree`, `WorktreeHoldsBranch`, `FetchFailed`, `MergeFailed`, `CheckoutFailed`, or `NothingToDo`; exit code `0` means synced/no action, `1` means a human decision is needed, and `2` means Git failed.

The Claude-specific hooks in `.claude/hooks/` are mechanical guardrails rather than CI replacements. `worktree-guard.ps1` blocks file writes from a worktree session back into the parent checkout. `mapper-verify-guard.ps1` blocks session completion when a mapper source file is dirty but the transcript contains neither a `BOOTCHECK VERDICT: PASS|WARN` nor a Mesen render/CHR match. `commit-pr-guard.ps1` rejects malformed commit subjects and PR titles before running `git commit` or `gh pr create/edit`. Hook failures fail open where a broken hook would otherwise wedge legitimate work.

## Lint-as-test tooling

Two complementary mechanisms keep Kotlin style and architectural conventions from regressing. Both run as part of `./gradlew test` — there is no separate "lint" task to remember.

| Layer | Tool | Lives in | Catches |
| --- | --- | --- | --- |
| AST rules | [Konsist](https://github.com/LemonAppDev/konsist) 0.13.0 | `src/test/kotlin/com/github/alondero/nestlin/testutil/KonsistArchitectureTest.kt` | Architectural and Kotlin-idiom rules: `Enum.entries` over `Enum.values()`, mapper classes in `gamepak/`, internal subsystem cross-imports. |
| Source-text patterns | Plain JUnit + regex or lexical scanning | `src/test/kotlin/com/github/alondero/nestlin/testutil/HeaderConstructionLintTest.kt`, `MapperCoverageLintTest.kt`, `TestAssertsLintTest.kt`, `TaskGraphLintTest.kt`, `CommentBanLintTest.kt`, `NativeCMakeLintTest.kt`, `src/test/kotlin/com/github/alondero/nestlin/lint/SaveStateStreamLintTest.kt` | Literal-byte rules that the AST does not expose: hand-built iNES headers (`ByteArray(16)`), Mesen2-test lane wiring, `kotlin.test` imports, `Assertions.fail(<string>)` overloads, native packaging task edges, the CMake platform-link guard, the source-comment ban, and save-state stream symmetry. These files own a shrinking-baseline pattern for grandfathered offenders. |

Why Konsist and not Detekt or ktlint: the project pins Kotlin 1.9.22; the latest Konsist line (0.17.x) embeds Kotlin 2.0.20 and would conflict. 0.13.0 matches the project's Kotlin toolchain, runs in the fast JUnit lane, and expresses rules in Kotlin next to existing tests — no YAML to maintain, no separate Gradle plugin to keep in lock-step. The trade-off is that rules whose signal is in literal source bytes (regex-shaped) stay in the older `*LintTest.kt` files; Konsist can host them via `KoFileDeclaration.text`, but doing so would lose the grandfathered-baseline migration machinery those tests use to shrink one offender at a time.

To add a new AST rule, copy an existing test in `KonsistArchitectureTest.kt` and start from `productionFiles()`. To add a new source-text lint, copy an existing `*LintTest.kt`, define a `RAW_*_PATTERNS` regex, an `EXCLUDED` set of files that legitimately mention the pattern, and a `BASELINE` set of grandfathered offenders that must only shrink.

`SaveStateStreamLintTest` is the save-state invariant: every production `saveState`/`save`/`saveRamState`/`serialize` method writing to `DataOutput` must mirror its paired `loadState`/`load`/`loadRamState`/`deserialize` method in primitive type, exact sequence, nested state calls, and version guards. The lexical scanner expands same-file stream helpers before comparing the two directions and fails if it inspects suspiciously few production pairs, so it cannot pass vacuously. Trailing load-only operations under an explicit legacy `version == N` guard older than the current `SaveState.VERSION` are migration compatibility code and are the one permitted asymmetry; new current-format writes must never use that exception.

`CommentBanLintTest` is the lexical ratchet for [ADR-0013](adr/0013-comment-free-codebase-policy.md). It scans Kotlin, Gradle, C, shell, PowerShell, Python, Lua, batch, CMake, YAML, properties, and XML-like source files while skipping comment-like text inside ordinary string literals. Shebangs and PowerShell `#requires` lines are functional directives and are exempt. The baseline is currently empty; if a difficult vendored import ever needs entries, record exact per-file comment counts and reduce them in later changes rather than letting them grow.

**Scope invariant:** start Konsist rules from `KonsistArchitectureTest.productionFiles()` rather than a bare `Konsist.scopeFromProduction()`. Konsist resolves the production source root by finding a `src/main/kotlin` directory anywhere under the project tree, so with the git worktrees this project parks under `.claude/worktrees/`, the unfiltered scope also returns every worktree's copy of the sources and reports violations against other branches' stale files — `./gradlew test` failed with 448 phantom violations on any machine that had a worktree checked out, while CI (no worktrees) stayed green. `productionFiles()` filters by absolute path and asserts the result is non-empty, so the rules can never pass vacuously by inspecting zero files.

## Coding and commit standards

Use Kotlin idioms already present in the codebase and keep changes focused. Conventional Commits are required by the repository hooks, for example:

```text
docs: add mapper troubleshooting workflow
fix(ppu): preserve vblank latch during pre-render
```

An agent may assist with analysis or edits, but the human author is responsible for reviewing every line and reporting which checks actually ran. See [CONTRIBUTING.md](../CONTRIBUTING.md) and [AGENTS.md](../AGENTS.md).

Release tooling and packaging checks are maintained in [Releasing](RELEASING.md); update that guide and the release skill when changing the distribution contract.
