$ErrorActionPreference = 'Stop'

try {
    $stdin = [Console]::In.ReadToEnd()
    if (-not $stdin) { exit 0 }
    $payload = $stdin | ConvertFrom-Json

    $cmd = $payload.tool_input.command
    if (-not $cmd) { exit 0 }

    $conventionalPattern = '^(feat|fix|docs|refactor|test|chore|perf|style|build|ci)(\([a-z0-9_\-\.\/]+\))?(!)?:\s+[^\s@].+$'

    function Extract-FlagValue([string]$command, [string[]]$flags) {
        foreach ($flag in $flags) {
            $escaped = [regex]::Escape($flag)
            $patterns = @(
                "(?:^|\s)$escaped\s*=\s*`"([^`"]+)`"",
                "(?:^|\s)$escaped\s*=\s*'([^']+)'",
                "(?:^|\s)$escaped\s*=\s*(\S+)",
                "(?:^|\s)$escaped\s+`"([^`"]+)`"",
                "(?:^|\s)$escaped\s+'([^']+)'",
                "(?:^|\s)$escaped\s+`$'([^']+)'",
                "(?:^|\s)$escaped\s+([^\s`"'-]\S*)"
            )
            foreach ($p in $patterns) {
                if ($command -match $p) {
                    return $Matches[1]
                }
            }
        }
        return $null
    }

    if ($cmd -match '\bgit\s+commit\b') {
        if ($cmd -match '--amend' -and $cmd -match '--no-edit' -and $cmd -notmatch '(-m|--message)') {
            exit 0
        }

        $msg = Extract-FlagValue $cmd @('-m', '--message', '-am', '-ma')
        if ($msg) {
            $subject = ($msg -split "`r?`n")[0].Trim()

            if ($subject -notmatch $conventionalPattern) {
                [Console]::Error.WriteLine("BLOCKED by commit-pr-guard hook:")
                [Console]::Error.WriteLine("  Commit message subject does not conform to Conventional Commits standard.")
                [Console]::Error.WriteLine("  Rejected subject: '$subject'")
                [Console]::Error.WriteLine("  Expected format: <type>(<optional-scope>): <description>")
                [Console]::Error.WriteLine("  Allowed types: feat, fix, docs, refactor, test, chore, perf, style, build, ci")
                [Console]::Error.WriteLine("  Example: fix(apu): defer frame counter reset by get-put phase (Closes #297)")
                exit 2
            }
        }
    }

    if ($cmd -match '\bgh\s+pr\s+(create|edit)\b') {
        $title = Extract-FlagValue $cmd @('-t', '--title')
        if ($title) {
            $subject = ($title -split "`r?`n")[0].Trim()

            if ($subject -notmatch $conventionalPattern) {
                [Console]::Error.WriteLine("BLOCKED by commit-pr-guard hook:")
                [Console]::Error.WriteLine("  PR title does not conform to Conventional Commits standard.")
                [Console]::Error.WriteLine("  Rejected title: '$subject'")
                [Console]::Error.WriteLine("  Expected format: <type>(<optional-scope>): <description>")
                [Console]::Error.WriteLine("  Allowed types: feat, fix, docs, refactor, test, chore, perf, style, build, ci")
                [Console]::Error.WriteLine("  Example: fix(apu): defer frame counter reset by get-put phase (Closes #297)")
                exit 2
            }
        }
    }

    exit 0
}
catch {
    [Console]::Error.WriteLine("commit-pr-guard hook error (allowing command): $_")
    exit 0
}
