#!/usr/bin/env python3
"""Cross-platform Claude Code hooks: guard.py worktree|commit|mapper-verify, plus pr-title for CI."""

from __future__ import annotations

import json
import os
import re
import shlex
import subprocess
import sys
from pathlib import Path

CONVENTIONAL = re.compile(
    r"^(feat|fix|docs|refactor|test|chore|perf|style|build|ci)(\([a-z0-9_./-]+\))?!?:\s+[^\s@].+$"
)
MAPPER_SOURCES = "src/main/kotlin/com/github/alondero/nestlin/gamepak/*.kt"
VERIFIED = re.compile(
    r"(?:BOOTCHECK VERDICT: (?:PASS|WARN)|frame \d+ render-output: MATCH)(?=\s|\\n|\\r|\"|$)"
)
EXPECTED = (
    "Expected <type>(<optional-scope>): <description>, with type one of "
    "feat, fix, docs, refactor, test, chore, perf, style, build, ci."
)


def subject_error(subject: str) -> str | None:
    subject = subject.strip()
    if subject.startswith(("Merge ", "Revert ")) or CONVENTIONAL.match(subject):
        return None
    return f"'{subject}' is not a Conventional Commit subject. {EXPECTED}"


def flag_value(tokens: list[str], short: str, long: str) -> str | None:
    for index, token in enumerate(tokens):
        if token.startswith(long + "="):
            return token.split("=", 1)[1]
        combined_short = short == "-m" and re.fullmatch(r"-[a-zA-Z]*m", token)
        if token in (short, long) or combined_short:
            return tokens[index + 1] if index + 1 < len(tokens) else None
    return None


def command_error(command: str) -> str | None:
    is_commit = re.search(r"\bgit\b[^|;&\n]*\bcommit\b", command)
    is_pr = re.search(r"\bgh\s+pr\s+(create|edit)\b", command)
    if not is_commit and not is_pr:
        return None
    segment = command[(is_commit or is_pr).start():]
    try:
        tokens = shlex.split(segment)
    except ValueError:
        return None
    value = flag_value(tokens, "-m", "--message") if is_commit else flag_value(tokens, "-t", "--title")
    if not value or value.lstrip().startswith("$("):
        return None
    return subject_error(value.strip().splitlines()[0])


def worktree_error(project: Path, target: str) -> str | None:
    parts = project.parts
    for index in range(len(parts) - 2):
        if parts[index].lower() == ".claude" and parts[index + 1].lower() == "worktrees":
            parent = Path(*parts[:index])
            break
    else:
        return None
    path = Path(os.path.normpath(project / target))
    if path.is_relative_to(project) or not path.is_relative_to(parent):
        return None
    return (
        f"this session runs in the worktree {project} but the write targets the parent checkout: {path}. "
        f"Write to {project / path.relative_to(parent)} instead."
    )


def mapper_error(dirty: list[str], transcript: str) -> str | None:
    if not dirty or VERIFIED.search(transcript):
        return None
    return (
        f"cartridge source changed ({', '.join(dirty)}) but no boot verification ran this session. "
        "The unit suite skips every real-ROM check. Run ./gradlew bootcheck -Prom=<rom using this mapper> "
        "and cite the verdict, or tell the user explicitly that no ROM was available."
    )


def run(mode: str, payload: dict) -> str | None:
    project = Path(os.environ.get("CLAUDE_PROJECT_DIR") or os.getcwd()).resolve()
    tool_input = payload.get("tool_input") or {}
    if mode == "commit":
        return command_error(tool_input.get("command") or "")
    if mode == "worktree":
        target = tool_input.get("file_path") or tool_input.get("notebook_path")
        return worktree_error(project, target) if target else None
    if mode == "mapper-verify":
        if payload.get("stop_hook_active"):
            return None
        status = subprocess.run(
            ["git", "-C", str(project), "status", "--porcelain", "--", MAPPER_SOURCES],
            capture_output=True, text=True, check=True,
        ).stdout
        transcript = Path(payload.get("transcript_path") or "")
        text = transcript.read_text(encoding="utf-8", errors="replace") if transcript.is_file() else ""
        return mapper_error([line[3:] for line in status.splitlines()], text)
    raise ValueError(f"unknown guard mode: {mode}")


def main(argv: list[str]) -> int:
    if argv[:1] == ["pr-title"]:
        error = subject_error(argv[1])
        if error:
            print(f"ERROR: PR title {error}", file=sys.stderr)
        return 1 if error else 0
    try:
        error = run(argv[0], json.load(sys.stdin))
    except Exception as failure:
        print(f"guard.py failed open: {failure}", file=sys.stderr)
        return 0
    if error:
        print(f"BLOCKED: {error}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
