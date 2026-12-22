# Nestlin documentation

Nestlin is a learning-focused NES emulator. This directory separates the information needed by players, bug reporters, contributors, and automation from the repository's machine-local notes.

## Start here

- [User guide](USER_GUIDE.md) — install, launch, controls, configuration, ROM formats, saves, and RetroAchievements.
- [Cheat codes](CHEATS.md) — code entry, supported NES/Famicom formats, application and session lifetime.
- [Troubleshooting](TROUBLESHOOTING.md) — common launch, input, audio, rendering, mapper, and test-environment failures.
- [Mapper support](../MAPPER_SUPPORT.md) — the compatibility matrix and known quirks.

## Develop here

- [Performance audit](PERFORMANCE.md) — measured rendering, audio and CPU dispatch optimisations, accuracy checks, benchmark commands and follow-up opportunities.
- [Development guide](DEVELOPMENT.md) — prerequisites, build commands, test lanes, tools and hooks.
- [Contributing](../CONTRIBUTING.md) — contribution, issue, pull-request, and documentation expectations.
- [Code of Conduct](../CODE_OF_CONDUCT.md) — respectful participation and reporting boundaries.
- [Releasing](RELEASING.md) — release artifacts, native libraries, validation, and rollback notes.

## Design and research notes

- [Architecture decision records](adr/) — decisions that should remain durable after an implementation changes.
- [Native RetroAchievements integration](../RA_INTEGRATION.md) — design, build, and runtime fallback details.
- [Manual RA acceptance script](MANUAL_RA_ACCEPTANCE.md) — per-OS validation steps for the RetroAchievements integration.

## Source-of-truth rule

User-visible behavior belongs in the [user guide](USER_GUIDE.md) or [troubleshooting guide](TROUBLESHOOTING.md). Build, test, and code-ownership rules belong in the [development guide](DEVELOPMENT.md) or [contributor guide](../CONTRIBUTING.md). Current mapper compatibility belongs in [`MAPPER_SUPPORT.md`](../MAPPER_SUPPORT.md). `AGENTS.md` (with the short `CLAUDE.md` pointer) is navigation and automation guidance for coding agents; it must link to, not replace, the human-facing documentation.

When a change affects behavior, update the relevant source-of-truth document in the same change. The documentation linter checks local links, required entry points, heading structure, and final newlines in CI and through the optional pre-commit hook.

Release tools: [packager](../tools/release.py), [release guard tests](../tools/test_release.py), [missing-native gate regression](../tools/test_native_ra_gate.py) and [release notes](releases/). Tool guides: [native library](../native/README.md) and [Mesen2 trace scripts](../tools/mesen-trace/README.md).
