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

Install the repository hooks once to run the lints before commits:

```bash
./tools/install-hooks.sh
```

PowerShell users can run `tools/install-hooks.ps1`. The hooks run the repository and documentation linters and check commit subjects.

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

## Documentation tooling contract

The repository maintainer owns the following small, dependency-light checks and hooks:

| Tool | Input and output | Exit codes |
| --- | --- | --- |
| `tools/docs_lint.py` | Reads the current checkout; prints failures to stderr or a passing summary to stdout. Checks required docs, headings, newlines, local links/images, and mapper-dispatch consistency. | `0` pass, `1` validation failure. |
| `tools/repo_lint.py` | Rejects tracked ROMs, saves, credentials, generated files, machine-local paths, and agent instructions over budget. | `0` pass, `1` validation failure. |
| `./gradlew docsLint` | Runs both Python linters through Gradle. Honors the `PYTHON` environment variable. | Gradle's success/failure code; a linter's `0`/`1` is propagated. |
| `tools/install-hooks.sh` / `.ps1` | Configures `core.hooksPath=.githooks` for the current checkout and prints the installed path. | `0` installed, non-zero if Git configuration fails. |
| `.githooks/pre-commit` / `.ps1` | Runs `tools/repo_lint.py` and `tools/docs_lint.py` before every commit. | `0` pass, `1` missing Python/lint failure. |
| `.githooks/commit-msg` / `.ps1` | Reads the commit-message file supplied by Git and validates the first line as a Conventional Commit. | `0` accepted, `1` rejected. |

Hooks are opt-in and must never be treated as a substitute for CI. The authoritative check is `.github/workflows/docs.yml` plus the `check` dependency on `docsLint`.

## Diagnostic and repository-maintenance tools

Because comments are banned in source and scripts, the operational contracts for these tools live here rather than in PowerShell comment-based help.

`tools/run-diag.ps1` runs one JUnit class or method with `--rerun-tasks`, then prints test status, failure details, `system-out`, and `system-err` extracted from `build/test-results/<task>/TEST-*.xml`. It exists because `--info` is too noisy, Gradle's up-to-date cache can hide output, and the rich console can inject null bytes that break text pipelines. Use `-TestClass <name>`, optionally `-Method <name>`, and `-Mesen` to target `testMesenComparison` instead of `test`. The process exits with Gradle's exit code, or `1` when no matching result XML exists.

`tools/sync-master.ps1` is the guarded checkout synchroniser. It fetches the configured remote, detects line-ending-only phantom diffs, stages those with `git add --renormalize .`, switches to the target branch when clean, fast-forwards with `git merge --ff-only`, and always prints stale-worktree age/dirty/unpushed state. It never hard-resets, stashes, commits, pushes, or mutates global Git configuration. Worktree removal happens only with explicit `-PruneWorktrees`, only for clean non-current worktrees with no unpushed commits; `-DryRun` performs no mutation. Returned statuses are `Synced`, `Renormalized`, `DirtyTree`, `WorktreeHoldsBranch`, `FetchFailed`, `MergeFailed`, `CheckoutFailed`, or `NothingToDo`; exit code `0` means synced/no action, `1` means a human decision is needed, and `2` means Git failed.

The Claude Code hooks in `.claude/hooks/guard.py` run on Windows, macOS and Linux and are tested by `tools/test_agent_hooks.py`. `worktree` mode blocks file writes from a worktree session back into the parent checkout. `mapper-verify` mode blocks session completion when a mapper source file is dirty but the transcript contains neither a `BOOTCHECK VERDICT: PASS|WARN` nor a Mesen render/CHR match. `commit` mode rejects malformed commit subjects and PR titles before running `git commit` or `gh pr create/edit`. Hook failures fail open where a broken hook would otherwise wedge legitimate work.

## Lints

Architecture and style rules are tests, mostly under `src/test/kotlin/com/github/alondero/nestlin/testutil/`, and run in `./gradlew test`. Each failure message explains its rule. Baselines may only shrink.
