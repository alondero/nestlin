$ErrorActionPreference = 'Stop'

try {
    $payload = [Console]::In.ReadToEnd() | ConvertFrom-Json

    $projectDir = $env:CLAUDE_PROJECT_DIR
    if (-not $projectDir) { $projectDir = (Get-Location).Path }

    $marker = '\.claude\worktrees\'
    $idx = $projectDir.ToLowerInvariant().IndexOf($marker.ToLowerInvariant())
    if ($idx -lt 0) { exit 0 }
    $parentRepo = $projectDir.Substring(0, $idx)

    $target = $payload.tool_input.file_path
    if (-not $target) { $target = $payload.tool_input.notebook_path }
    if (-not $target) { exit 0 }

    if (-not [System.IO.Path]::IsPathRooted($target)) {
        $target = Join-Path $projectDir $target
    }
    $target = [System.IO.Path]::GetFullPath($target)

    $t = $target.ToLowerInvariant()
    $wt = ($projectDir.TrimEnd('\') + '\').ToLowerInvariant()
    $pr = ($parentRepo.TrimEnd('\') + '\').ToLowerInvariant()

    if ($t.StartsWith($wt)) { exit 0 }
    if ($t.StartsWith($pr)) {
        $relative = $target.Substring($parentRepo.TrimEnd('\').Length).TrimStart('\')
        [Console]::Error.WriteLine(
            "BLOCKED: this session runs in the worktree '$projectDir' but the write targets the PARENT repo: $target. " +
            "Use the worktree path instead: $(Join-Path $projectDir $relative)")
        exit 2
    }
    exit 0
}
catch {
    [Console]::Error.WriteLine("worktree-guard hook error (allowing call): $_")
    exit 0
}
