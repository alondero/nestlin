#!/usr/bin/env bash

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PS_SCRIPT="$SCRIPT_DIR/sync-master.ps1"

if command -v cygpath >/dev/null 2>&1; then
    PS_SCRIPT="$(cygpath -w "$PS_SCRIPT")"
fi

if ! command -v powershell.exe >/dev/null 2>&1; then
    echo "tools/sync-master.sh: powershell.exe not found on PATH" >&2
    echo "  (This wrapper is for Windows / Git Bash. Run sync-master.ps1 directly" >&2
    echo "   from PowerShell on other platforms.)" >&2
    exit 127
fi

exec powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$PS_SCRIPT" "$@"
