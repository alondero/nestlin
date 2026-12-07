# Nestlin agent guide

Nestlin is a Kotlin 1.9 / JavaFX 21 NES emulator on JDK 21. Human-facing documentation starts at `docs/README.md`; this file is only the agent routing layer.

## Required workflow

- Inspect `git status --short` before editing. Preserve unrelated user changes and stay inside the active worktree.
- For a reported bug, reproduce it with a failing regression test before fixing it. Run the narrowest relevant check, then `./gradlew test` for production-code changes.
- For documentation or configuration changes, run `python tools/docs_lint.py` or `./gradlew docsLint`.
- Report the commands actually run and every skipped optional dependency. A green `./gradlew test` excludes external-ROM, Mesen2, native-RA, and performance lanes.
- Do not commit copyrighted ROMs, BIOS files, credentials, tokens, private logs, generated output, or machine-local paths. Machine-specific setup belongs in ignored `CLAUDE.local.md`.

## Task routing

- Build lanes, hooks, and tooling contracts: `docs/DEVELOPMENT.md`.
- Subsystem ownership and threading/state boundaries: `docs/ARCHITECTURE.md` and `CONTEXT.md`.
- Test policy: read `docs/TESTING_STRATEGY.md` before adding tests. Use `testutil.TestRomBuilder`, `testutil.assertThrowsWithMessage`, and structured state evidence in preference to screenshots.
- Mapper work: invoke the `new-mapper` skill. Decode the ROM with `python tools/rom_info.py info <rom>` before mapper code. Because the fast suite can false-green real games, finish with the applicable `bootcheck`, `diverge`, or Mesen2 evidence and update `MAPPER_SUPPORT.md`.
- Game-specific repros: invoke `replay-bug`. Mesen2 oracle work: invoke `mesen`. Hardware semantics: invoke `nes-emulation-expert`.
- User-visible behavior, controls, files, flags, compatibility, commands, and invariants require source-of-truth documentation in the same change; use the map in `docs/DOCUMENTATION_STANDARDS.md`.

## Enforcement map

Style and architecture rules are executable, not prose: `KonsistArchitectureTest` plus the `*LintTest` classes in `src/test/kotlin/com/github/alondero/nestlin/testutil/` run in `./gradlew test`. When a recurring failure is mechanically checkable, extend those tests instead of adding instructions here.
