# ADR-0014: Agent instruction budget

**Status:** Accepted
**Date:** 2026-12-22
**Context:** The repository carried about 160 KB of agent-facing prose: root instructions, six skills, and architecture, testing and documentation standards. Most of it restated the code, some contradicted it, and nobody had measured whether it helped.

## Decision

`AGENTS.md` holds only what an automated check cannot catch, within the budget in `tools/repo_lint.py`. There are no skills, per-tool rule files or agent glossaries. A rule that can be checked becomes a lint, hook or test.

New agent text must beat the current text by at least 2 points out of 20 in a test like the one below, with the threshold fixed beforehand. Otherwise it is not added.

## Evidence

Three isolated runs per condition on two real issues: VRC6 PPU banking (#355) and the complete nestest oracle (#334). Code was identical; only the text differed. Scores are 14 points from hidden behaviour probes and injected mutations plus 6 from a separate judge model that saw only shuffled, unlabelled code diffs.

| Condition | VRC6 median | Oracle median | Score / 20 | Mean cost | Median time |
| --- | --- | --- | --- | --- | --- |
| A: all instructions and skills | 19.25 | 18.25 | 18.75 | $1.30 | 528 s |
| B: minimal root plus domain text | 19.25 | 17.50 | 18.38 | $1.42 | 586 s |
| C: minimal root only | 19.00 | 18.00 | 18.50 | $1.27 | 402 s |

Neither A nor B reached C + 2, so their extra text was deleted. One B run lost 2 points to a timing race in an unrelated test; without it B scores 18.75, which does not change the result.

## Limits

Both tasks scored near the ceiling, so small differences are noise and a benefit on harder tasks could be missed. Release, Mesen2 and replay-debugging skills were removed under the same rule without a task that exercised them. One subject model was tested.

## Consequences

- Facts about external tools live beside the tool, such as `tools/mesen-trace/README.md` and the replay command's usage text.
- Recurring agent mistakes are fixed with checks, not with new prose.

## References

- `tools/repo_lint.py`, `tools/docs_lint.py`, `.claude/hooks/guard.py`, `MapperContractTest`, `KonsistArchitectureTest`.
