#!/usr/bin/env python3
"""Reject tracked files that must never be committed: ROMs, saves, credentials, machine-local paths."""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ALLOWED_ROMS = {"src/test/resources/nestest.nes"}
FORBIDDEN_SUFFIXES = {
    ".nes", ".fds", ".unf", ".unif", ".7z", ".zip", ".rar", ".sav", ".srm", ".nstl", ".state",
    ".pem", ".p12", ".pfx", ".jks", ".keystore", ".key", ".log", ".hprof", ".dmp",
}
ALLOWED_LOGS = {"src/test/resources/nestest.log"}
ROM_MAGIC = (b"NES\x1a", b"FDS\x1a", b"UNIF")
SECRET = re.compile(
    rb"-----BEGIN [A-Z ]*PRIVATE KEY-----|\bgh[pousr]_[A-Za-z0-9]{36}|\bgithub_pat_[A-Za-z0-9_]{60,}"
    rb"|\bAKIA[0-9A-Z]{16}\b|\bsk-[A-Za-z0-9-]{32,}"
)
MACHINE_PATH = re.compile(rb"\b[A-Za-z]:\\{1,2}(?:src|Users|Media)\\|/home/alond\b|/Users/[a-z]+/")
MACHINE_PATH_EXEMPT = ("tools/rom_info.py", "native/rcheevos/", "src/test/", "tools/repo_lint.py", "tools/test_repo_lint.py", "tools/tests/")

AGENT_TEXT = re.compile(
    r"(?:^|/)(?:AGENTS|CLAUDE|GEMINI|CONTEXT|SKILL)\.md$|(?:^|/)copilot-instructions\.md$"
    r"|(?:^|/)\.(?:cursorrules|windsurfrules)$|^\.(?:agents|devin|cursor)/|^\.claude/(?:skills|agents|commands|rules|output-styles)/",
    re.IGNORECASE,
)
AGENT_TEXT_BUDGET = {"AGENTS.md": 1024, "CLAUDE.md": 64}


def problem(path: str, data: bytes) -> str | None:
    if path in ALLOWED_ROMS or path in ALLOWED_LOGS:
        return None
    if Path(path).suffix.lower() in FORBIDDEN_SUFFIXES or data.startswith(ROM_MAGIC):
        return "ROM, save, archive, log or key material must not be tracked"
    if path.startswith("build/") or Path(path).name == "CLAUDE.local.md":
        return "generated or machine-local file must not be tracked"
    if AGENT_TEXT.search(path):
        budget = AGENT_TEXT_BUDGET.get(path, 0)
        if len(data) > budget:
            return (
                f"agent instructions use {len(data)} bytes of a {budget}-byte budget; enforce the rule in a lint or "
                "test, or show it earns its context with the evaluation in docs/adr/0014-agent-instruction-budget.md"
            )
    if SECRET.search(data) and not path.endswith("test_repo_lint.py"):
        return "looks like it contains a credential"
    if b"\0" not in data and not path.startswith(MACHINE_PATH_EXEMPT):
        match = MACHINE_PATH.search(data)
        if match:
            return f"contains a machine-local path ({match.group().decode()}); use an environment variable"
    return None


def main() -> int:
    listed = subprocess.run(["git", "ls-files", "-z"], cwd=ROOT, capture_output=True, check=True).stdout
    paths = [name for name in listed.decode().split("\0") if name and (ROOT / name).is_file()]
    if not paths:
        print("Repository lint inspected no files.", file=sys.stderr)
        return 1
    errors = [f"{path}: {error}" for path in paths if (error := problem(path, (ROOT / path).read_bytes()))]
    for error in errors:
        print(f"- {error}", file=sys.stderr)
    if not errors:
        print(f"Repository lint passed ({len(paths)} tracked files checked).")
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
