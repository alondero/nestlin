#!/usr/bin/env python3
from __future__ import annotations

import unittest

import docs_lint
import repo_lint


class RepoLint(unittest.TestCase):
    def test_rejects_what_must_never_be_tracked(self):
        cases = {
            "testroms/game.nes": b"",
            "renamed.bin": b"NES\x1a rest",
            "saves/game.sav": b"",
            "build/out.txt": b"",
            "CLAUDE.local.md": b"",
            "notes.md": b"see X:\\src\\nestlin",
            "config.yml": b"token: ghp_" + b"a" * 36,
            "id": b"-----BEGIN RSA PRIVATE KEY-----",
        }
        for path, data in cases.items():
            self.assertIsNotNone(repo_lint.problem(path, data), path)

    def test_accepts_ordinary_sources_and_the_bundled_fixture(self):
        self.assertIsNone(repo_lint.problem("src/main/kotlin/A.kt", b"class A"))
        self.assertIsNone(repo_lint.problem("src/test/resources/nestest.nes", b"NES\x1a"))

    def test_agent_instructions_have_a_budget_and_no_second_home(self):
        text = b"Prefer clarity.\n"
        self.assertIsNone(repo_lint.problem("AGENTS.md", text))
        self.assertIsNotNone(repo_lint.problem("AGENTS.md", text * 100))
        for path in (
            ".claude/skills/mapper/SKILL.md", ".claude/skills/mapper/notes.txt", ".agents/skills", ".cursor/rules/a.mdc",
            ".devin/skills/r/SKILL.md", ".github/copilot-instructions.md", "CONTEXT.md", "src/AGENTS.md", ".cursorrules",
        ):
            self.assertIsNotNone(repo_lint.problem(path, text), path)
        self.assertIsNone(repo_lint.problem(".claude/hooks/guard.py", text))

    def test_claude_md_only_imports_the_canonical_file(self):
        self.assertEqual("@AGENTS.md", (repo_lint.ROOT / "CLAUDE.md").read_text().strip())
        self.assertFalse((repo_lint.ROOT / "AGENTS.md").is_symlink())

    def test_the_checkout_is_clean(self):
        self.assertEqual(0, repo_lint.main())


class DocsLint(unittest.TestCase):
    def test_orphans_are_pages_no_entry_point_reaches(self):
        root = docs_lint.ROOT
        links = {"README.md": ["docs/a.md"], "docs/a.md": ["docs/b.md"], "docs/b.md": [], "docs/lost.md": []}
        pages = [root / name for name in links]
        graph = {root / name: [root / target for target in targets] for name, targets in links.items()}
        self.assertEqual([root / "docs/lost.md"], docs_lint.unreachable(pages, graph))

    def test_the_documentation_is_valid(self):
        self.assertEqual([], docs_lint.check())


if __name__ == "__main__":
    unittest.main()
