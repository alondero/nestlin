# ADR-0012: Build, test-lane, and static-analysis decisions

**Status:** Accepted
**Date:** 2026-12-09
**Context:** Build and verification policy was spread across comments in `build.gradle.kts`, lint tests, scripts, and CI configuration. Several choices exist specifically to avoid silent skips and false-green verification.

## Decision

### Test lanes

- Test lanes are tag-driven. There is deliberately no hand-maintained list of test classes in the build file because such a list previously went stale and omitted mapper regression tests.
- The fast `test` lane is hermetic and excludes `mesen`, `externalRom`, `nativeRa`, and `performance` tags.
- `testMesenComparison` includes only the `mesen` lane and forwards `MESEN2_PATH` explicitly because the Gradle daemon does not reliably inherit shell environment changes.
- `testNativeRa` includes only the `nativeRa` lane, depends on the native build/copy/manifest chain, and points JNA at the freshly built library.
- `testPerformance` runs allocation-sensitive tests in an isolated JVM with constrained resources. It is part of `check` so performance guards cannot be forgotten.
- Mapper coverage lint verifies that mapper regression tests are in the correct lane. “Forgot to wire the test” must be a red build, not a silent skip.
- Mesen2 oracle processes are pooled per ROM rather than per suite because Mesen2 v2.1.1's Lua API cannot load or swap a ROM in an existing process. Same-ROM multi-frame captures share one boot; different-ROM cases pay bounded separate boots. Session cleanup is a best-effort JVM shutdown hook with forced termination as the fallback.

### Static analysis

- Konsist is used for Kotlin architectural rules because it runs as a normal JUnit test in the existing fast lane. Detekt or ktlint would add a separate plugin/toolchain alignment problem for rules that are project-specific Kotlin code.
- Konsist is pinned to the version whose embedded Kotlin compiler remains compatible with the project's Kotlin toolchain. Upgrading it requires an explicit compatibility check rather than floating to the newest release.
- Production Konsist scopes are narrowed to the root project's `src/main/kotlin`. `Konsist.scopeFromProduction()` can discover nested `src/main/kotlin` trees inside checked-out worktrees and judge other branches' stale files as production code.
- Every scoped lint rule needs a vacuous-green guard. A rule that inspects zero files must fail loudly rather than pass.
- Tests that plant file-system probes must create unique directories under ignored build scratch space, write with `CREATE_NEW`, and recursively delete only the unique directory they created. A test must never write into or clean a real worktree path.
- Konsist resolves the production-scope file list once per JVM. Tests that plant a source tree during the run must read that tree through an explicit `scopeFromDirectory` path rather than expecting it to appear in the cached production scope.
- Literal source-byte rules stay in focused lint tests when the signal is textual rather than a good fit for the Konsist AST.
- Lexical Kotlin scanning treats backtick identifiers as atomic. Apostrophes are legal inside descriptive backtick test names and must not be mistaken for character/string delimiters.
- Ratchet baselines only shrink. A grandfathered violation that disappears must be removed from the baseline in the same change, locking in progress.
- Agent-facing instructions have one canonical root (`AGENTS.md`); compatibility files point there instead of carrying duplicated copies. Session-injected text is linted because duplication drifts and every always-loaded token has context cost.
- New oracle-dependent tests use loud requirement extensions rather than bare assumptions. A missing oracle must be a visible skip or configured failure, never silent green.

### Gradle packaging and task graph

- Plain `jar`, `test`, `testPerformance`, `shadowJar`, and verification `JavaExec` tasks that run from the runtime classpath all declare explicit reachability to the native manifest/copy tasks. Gradle 8.5 implicit-dependency validation treats transitive output consumption as a build error when undeclared.
- `validateTaskGraph` checks transitive reachability rather than only direct `dependsOn` edges. An intermediate aggregator is acceptable, but removing reachability is not.
- `TaskGraphLintTest` guards the source-text side; `validateTaskGraph` guards the resolved DAG. They complement each other because either side can be bypassed independently.
- Native-library packaging is opt-in. The default JVM test path must work on machines without a C compiler or the native library.
- Downloading prebuilt native assets is best-effort. Network or release-shape failure cannot break a normal build.
- Gson is used for JSON manipulation in build logic because it avoids Groovy/Kotlin overload-resolution failures in `JsonOutput` and keeps build code typed and boring.
- Release packaging validates the actual native launcher and bundled runtime without depending on host Java. Required legal/documentation files are mandatory packaging inputs, native asset names stay stable for Gradle fetch compatibility, and generated smoke ROMs are packaging fixtures rather than game-accuracy evidence.

### Documentation and repository mechanics

- Documentation lint is part of normal verification and remains dependency-free. It must not require a Node toolchain or documentation website build.
- Project text files use CRLF except shell scripts, which use LF. `.gitattributes` is the authority; phantom line-ending diffs are fixed by renormalisation rather than destructive resets. Explicit `text` attributes override Git's content sniffing so a stray NUL cannot turn a source file into an unmergeable binary. Pinning `eol` also avoids the stat-cache mismatch produced when `core.autocrlf=true` meets files committed before the attribute existed.
- Extensionless Bash hooks under `.githooks/` stay LF because a CRLF shebang is interpreted as `bash\r` on POSIX. PowerShell hook files follow the project's normal CRLF policy.
- Scripts and Gradle tasks fail loudly with machine-actionable output where possible. Silent skips are reserved for genuinely optional capabilities and must be diagnosable through explicit verification commands.
- PowerShell build and repository scripts remain compatible with Windows PowerShell 5.1. They avoid `if` as an expression, use explicit JSON line construction where here-string parsing is brittle, read `Get-FileHash` through its strongly typed `.Hash` property, and merge native stderr through `cmd /c` where PowerShell would otherwise wrap diagnostics in error records. Hook scripts remain ASCII-only because PowerShell 5.1 can mis-parse non-ASCII string literals.
- Repository automation treats untracked files and detached `HEAD` as requiring a human decision. Worktree branch lookup uses `git rev-parse --verify` rather than `show-ref` because the former understands remote shorthand, and successful `rev-parse --verify --quiet` output is explicitly swallowed because quiet only suppresses failure diagnostics.
- Hook scripts fail open when the hook itself is broken. A guardrail must never make otherwise legitimate development impossible.
- Commit-message validation strips a leading UTF-8 byte-order mark before matching and uses portable POSIX extended regular expressions in Bash rather than assuming Perl-compatible `\s` or character-class behaviour.
- Native build scripts prefer platform SHA-256 tools in a defined fallback order and fail visibly if none can produce a digest; an empty checksum must never be packaged as valid.

## Consequences

- Adding a test lane means adding a tag and lane wiring, not editing a class list.
- Adding a static-analysis rule means adding a JUnit/lint test and considering the root-scope and vacuous-green invariants.
- Changing packaging requires the dry-run Gradle warning check, the source lint, and the runtime DAG validator.
- CI and local verification should prefer precise lanes over a single opaque “run everything” command.

## References

- `TaskGraphLintTest`, `MapperCoverageLintTest`, `KonsistArchitectureTest`, `docs/TESTING_STRATEGY.md`, and issues #21, #28, #112, #153, #267, #312, and #314.
