$ErrorActionPreference = 'Stop'

try {
    $payload = [Console]::In.ReadToEnd() | ConvertFrom-Json

    if ($payload.stop_hook_active) { exit 0 }

    $projectDir = $env:CLAUDE_PROJECT_DIR
    if (-not $projectDir) { $projectDir = (Get-Location).Path }

    $pathspec = 'src/main/kotlin/com/github/alondero/nestlin/gamepak/Mapper*.kt'
    $status = & git -C $projectDir status --porcelain -- $pathspec 2>$null
    if ($LASTEXITCODE -ne 0) { exit 0 }
    $dirty = @($status | Where-Object { $_ -and $_.Trim().Length -gt 0 })
    if ($dirty.Count -eq 0) { exit 0 }

    $transcript = $payload.transcript_path
    $verified = $false
    if ($transcript -and (Test-Path $transcript)) {
        $text = Get-Content -Raw -LiteralPath $transcript
        if ($text -match 'BOOTCHECK VERDICT:\s*(PASS|WARN)\b' -or
            $text -match 'render-output:\s*\bMATCH\b' -or
            $text -match 'CHR banks:\s*\bMATCH\b') {
            $verified = $true
        }
    }

    if ($verified) { exit 0 }

    $changed = ($dirty | ForEach-Object { $_.Substring([Math]::Min(3, $_.Length)) }) -join ', '
    $msg = "BLOCKED: you changed mapper source ($changed) but no boot verification ran this session. " +
        "A passing unit suite does not prove a real game boots - the Mesen2 gates skip when the " +
        "oracle/ROM is absent. Run the oracle-free smoke and cite the verdict before finishing:`n" +
        "  ./gradlew bootcheck -Prom=<path-to-a-rom-for-this-mapper>`n" +
        "Address a FAIL (did not load / blank screen) before claiming done. If you genuinely cannot " +
        "run it (no ROM available), say so explicitly to the user instead of stopping silently."
    [Console]::Error.WriteLine($msg)
    exit 2
}
catch {
    [Console]::Error.WriteLine("mapper-verify-guard hook error (allowing stop): $_")
    exit 0
}
