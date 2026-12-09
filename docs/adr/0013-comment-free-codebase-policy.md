# ADR-0013: Comment-free codebase policy

**Status:** Accepted
**Date:** 2026-12-09
**Context:** Nestlin accumulated a very large body of inline comments. Many repeated the code, recorded stale implementation history, or excused incomplete implementations. Others contained real architectural and hardware decisions that were invisible unless a reader opened exactly the right source file.

## Decision

Source files are moving to a comment-free policy. Inline comments are not the accepted place for explanatory, historical, or architectural knowledge.

Knowledge previously held in comments is handled by audience:

- Hardware and architecture decisions that are hard to reverse or surprising without context belong in grouped ADRs under `docs/adr/`.
- User-facing behaviour belongs in the user guide.
- Contributor workflow and verification policy belong in the development and testing guides.
- Mapper support evidence belongs in `MAPPER_SUPPORT.md`.
- Module ownership and current subsystem shape belong in `docs/ARCHITECTURE.md`.
- Incomplete or hacky implementations belong in tracked issues, not in apologetic comments.
- Tests should communicate intent through descriptive names, fixtures, assertions, and failure messages.

Functional directives that only look like comments are exempt. The canonical examples are shell/Python shebangs and PowerShell `#requires` directives. Syntax that is not a comment in the host format, such as a negated `.gitignore` pattern, is outside the ban. Machine-required directives with no comment semantics may also be exempted explicitly by the lint implementation.

## Ratchet

The comment ban is enforced as a ratchet rather than assuming one sweep is perfect. Existing violations may be baselined temporarily, but the baseline can only shrink. New comments fail verification.

The preferred end state is a zero-entry baseline, and the initial sweep reached that state. If vendored or otherwise difficult files ever need entries, they may be listed temporarily so the sweep does not conflate upstream-reference preservation with new first-party comment growth.

## Classification used for the initial sweep

- **Tautology:** restates what the code or a well-named test already says. Deleted.
- **Stale:** describes removed code, old implementations, or historical details that no longer affect current behaviour. Deleted.
- **Excuse:** apologises for or normalises a hacky/incomplete implementation. Deleted and represented by a GitHub issue where the underlying work is still real.
- **Decision record:** captures a non-obvious trade-off or hardware/ownership decision. Moved into the grouped ADRs `0004` through `0012`, then deleted from source.

## Consequences

- Pull requests should not add explanatory comments. If knowledge is important enough to preserve, it belongs in the appropriate durable document.
- Self-explanatory naming and tests become part of the correctness contract rather than optional style.
- The lint rule bans comments in code/config/script formats the repository owns or vendors. It does not attempt to parse Markdown prose as code comments.
- Deleting comments must not delete attribution or license text required by third-party licenses. Repository-level license and notice files remain authoritative.

## References

- ADR-0004 through ADR-0012 for the grouped decisions migrated out of source comments.
- Issues #351 through #360 for hacky or incomplete implementations whose excuse comments were removed during the initial sweep.
- `docs/DOCUMENTATION_STANDARDS.md`, `docs/ARCHITECTURE.md`, `docs/TESTING_STRATEGY.md`, and `MAPPER_SUPPORT.md`.
