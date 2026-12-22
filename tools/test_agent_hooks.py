#!/usr/bin/env python3
from __future__ import annotations

import importlib.util
import json
import os
import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GUARD = ROOT / ".claude/hooks/guard.py"
SPEC = importlib.util.spec_from_file_location("guard", GUARD)
guard = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(guard)


class CommitSubjects(unittest.TestCase):
    def test_accepts_conventional_and_generated_subjects(self):
        for subject in ("fix(ppu): keep latch", "feat!: drop v1", "Merge branch 'x'", "Revert \"fix: y\""):
            self.assertIsNone(guard.subject_error(subject), subject)

    def test_rejects_other_subjects(self):
        for subject in ("update stuff", "fix:", "fix: @file", "wip: x"):
            self.assertIsNotNone(guard.subject_error(subject), subject)

    def test_reads_the_subject_out_of_shell_commands(self):
        blocked = (
            'git commit -m "bad subject"',
            "git -C repo commit -am 'bad subject'",
            'cd x && git commit --message="bad subject"',
            'gh pr create --title "bad title" --body b',
            'gh pr edit 3 -t "bad title"',
        )
        allowed = (
            'git commit -m "fix: good"',
            'git commit -m "fix: good\n\nbody text"',
            "git commit -F message.txt",
            'git commit -m "$(cat <<EOF\nfix: heredoc\nEOF\n)"',
            'git log --grep "commit -m bad"; ls',
            "ls -m",
        )
        for command in blocked:
            self.assertIsNotNone(guard.command_error(command), command)
        for command in allowed:
            self.assertIsNone(guard.command_error(command), command)


class WorktreeWrites(unittest.TestCase):
    project = Path("/repo/.claude/worktrees/feature")

    def test_only_parent_checkout_writes_are_blocked(self):
        self.assertIsNotNone(guard.worktree_error(self.project, "/repo/src/A.kt"))
        self.assertIsNotNone(guard.worktree_error(self.project, "../../../src/A.kt"))
        self.assertIsNone(guard.worktree_error(self.project, "src/A.kt"))
        self.assertIsNone(guard.worktree_error(self.project, "/elsewhere/A.kt"))
        self.assertIsNone(guard.worktree_error(Path("/repo"), "/repo/src/A.kt"))


class MapperVerification(unittest.TestCase):
    def test_requires_boot_evidence_only_when_dirty(self):
        self.assertIsNone(guard.mapper_error([], ""))
        self.assertIsNotNone(guard.mapper_error(["Mapper4.kt"], "tests passed"))
        self.assertIsNotNone(guard.mapper_error(["Mapper4.kt"], "BOOTCHECK VERDICT: FAIL"))
        for evidence in ("BOOTCHECK VERDICT: PASS", "BOOTCHECK VERDICT: WARN\\nrendered", "m33 frame 60 render-output: MATCH"):
            self.assertIsNone(guard.mapper_error(["Mapper4.kt"], evidence), evidence)

    def test_prose_describing_the_verdict_is_not_evidence(self):
        for prose in ("prints `BOOTCHECK VERDICT: PASS|WARN|FAIL`", "a `BOOTCHECK VERDICT: PASS` line", "render-output: MATCH"):
            self.assertIsNotNone(guard.mapper_error(["Mapper4.kt"], prose), prose)


class Wiring(unittest.TestCase):
    def test_every_configured_hook_command_blocks_and_allows(self):
        settings = json.loads((ROOT / ".claude/settings.json").read_text(encoding="utf-8"))
        commands = [
            hook["command"]
            for groups in settings["hooks"].values() for group in groups for hook in group["hooks"]
        ]
        self.assertEqual({"worktree", "commit", "mapper-verify"}, {command.split()[-1] for command in commands})
        commit = next(command for command in commands if command.endswith(" commit"))
        environment = {**os.environ, "CLAUDE_PROJECT_DIR": str(ROOT)}
        for message, code in (("bad", 2), ("fix: good", 0)):
            payload = json.dumps({"tool_input": {"command": f"git commit -m '{message}'"}})
            result = subprocess.run(["sh", "-c", commit], input=payload, text=True, capture_output=True, cwd=ROOT, env=environment)
            self.assertEqual(code, result.returncode, result.stderr)

    def test_pr_title_mode_for_ci(self):
        for title, code in (("fix: ok", 0), ("nope", 1)):
            self.assertEqual(code, subprocess.run([sys.executable, str(GUARD), "pr-title", title], capture_output=True).returncode)


if __name__ == "__main__":
    unittest.main()
