#!/usr/bin/env bash

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PS_SCRIPT="$SCRIPT_DIR/sync-master.Tests.ps1"

if command -v cygpath >/dev/null 2>&1; then
    PS_SCRIPT_WIN="$(cygpath -w "$PS_SCRIPT")"
else
    PS_SCRIPT_WIN="$PS_SCRIPT"
fi

if ! command -v powershell.exe >/dev/null 2>&1; then
    echo "run-tests.sh: powershell.exe not found on PATH" >&2
    exit 127
fi

exec powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "Invoke-Pester -Script '$PS_SCRIPT_WIN'"
