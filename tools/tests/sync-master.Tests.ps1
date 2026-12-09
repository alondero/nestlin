
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$scriptPath = Join-Path $here '..\sync-master.ps1'

. $scriptPath



function New-TempRepo {
    $path = Join-Path ([System.IO.Path]::GetTempPath()) ("sync-master-test-" + [System.Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $path | Out-Null
    Push-Location $path
    try {
        git init -q -b master 2>&1 | Out-Null
        git config user.email 'sync-master-test@example.com' | Out-Null
        git config user.name 'sync-master-test' | Out-Null
        git config core.autocrlf false | Out-Null
        git commit --allow-empty -q -m 'initial' | Out-Null
    } finally {
        Pop-Location
    }
    return $path
}

function New-TempRepoWithRemote {
    param([string]$RemoteName = 'origin')
    $path = New-TempRepo
    $remotePath = Join-Path ([System.IO.Path]::GetTempPath()) ("sync-master-remote-" + [System.Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $remotePath | Out-Null
    Push-Location $remotePath
    try {
        git init -q --bare 2>&1 | Out-Null
    } finally {
        Pop-Location
    }
    Push-Location $path
    try {
        git remote add $RemoteName $remotePath | Out-Null
        git push -q $RemoteName master | Out-Null
    } finally {
        Pop-Location
    }
    return $path
}

function Remove-TempRepo {
    param([string]$Path)
    if (Test-Path $Path) { Remove-Item -Recurse -Force $Path }
}

function Write-FileWithEol {
    param(
        [string]$RepoPath,
        [string]$RelPath,
        [string]$Content,
        [ValidateSet('LF','CRLF')][string]$LineEnding = 'LF'
    )
    $eol = if ($LineEnding -eq 'LF') { "`n" } else { "`r`n" }
    $normalised = ($Content -replace "`r`n", "`n") -replace "`n", $eol
    $full = Join-Path $RepoPath $RelPath
    $dir = Split-Path -Parent $full
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
    [System.IO.File]::WriteAllBytes($full, [System.Text.Encoding]::ASCII.GetBytes($normalised))
}

function Set-PhantomScenario {
    param([string]$RepoPath)
    Push-Location $RepoPath
    try {
        $crlf = "`r`n"
        $content = "line1$crlf" + "line2$crlf"
        $path = Join-Path $RepoPath 'sample.txt'
        [System.IO.File]::WriteAllBytes($path, [System.Text.Encoding]::ASCII.GetBytes($content))

        git add sample.txt | Out-Null
        git commit -q -m 'init' | Out-Null

        $attr = '*.txt text eol=crlf'
        [System.IO.File]::WriteAllBytes(
            (Join-Path $RepoPath '.gitattributes'),
            [System.Text.Encoding]::ASCII.GetBytes($attr))
        git add .gitattributes | Out-Null
        git commit -q -m 'pin eol' | Out-Null

        [System.IO.File]::WriteAllBytes($path, [System.Text.Encoding]::ASCII.GetBytes($content))
        git update-index --really-refresh 2>&1 | Out-Null

        $status = git status --porcelain
        $diff = git diff --ignore-cr-at-eol
        $diffCached = git diff --cached --ignore-cr-at-eol
        if (-not $status -or $diff -or $diffCached) {
            throw "Phantom scenario setup failed. status='$status' diff='$diff' diffCached='$diffCached'"
        }
    } finally {
        Pop-Location
    }
}

function Set-RealDirtyScenario {
    param([string]$RepoPath)
    Push-Location $RepoPath
    try {
        Write-FileWithEol -RepoPath $RepoPath -RelPath 'real.txt' -Content "before`n" -LineEnding 'LF' | Out-Null
        git add real.txt | Out-Null
        git commit -q -m 'init' | Out-Null
        Write-FileWithEol -RepoPath $RepoPath -RelPath 'real.txt' -Content "after`n" -LineEnding 'LF' | Out-Null
    } finally {
        Pop-Location
    }
}


Describe 'Test-IsPhantomDirty' {
    It 'returns $false on a clean repo' {
        $repo = New-TempRepo
        try {
            Test-IsPhantomDirty -RepoPath $repo | Should Be $false
        } finally { Remove-TempRepo $repo }
    }

    It 'returns $true on a phantom-CRLF dirty repo' {
        $repo = New-TempRepo
        try {
            Set-PhantomScenario -RepoPath $repo
            Test-IsPhantomDirty -RepoPath $repo | Should Be $true
        } finally { Remove-TempRepo $repo }
    }

    It 'returns $false on a real (non-line-ending) dirty repo' {
        $repo = New-TempRepo
        try {
            Set-RealDirtyScenario -RepoPath $repo
            Test-IsPhantomDirty -RepoPath $repo | Should Be $false
        } finally { Remove-TempRepo $repo }
    }

    It 'returns $false when phantom is mixed with an untracked file' {
        $repo = New-TempRepo
        try {
            Set-PhantomScenario -RepoPath $repo
            Set-Content -Path (Join-Path $repo 'new.txt') -Value 'untracked' -NoNewline
            Test-IsPhantomDirty -RepoPath $repo | Should Be $false
        } finally { Remove-TempRepo $repo }
    }
}

Describe 'Get-PhantomFiles' {
    It 'returns an empty array on a clean repo' {
        $repo = New-TempRepo
        try {
            @(Get-PhantomFiles -RepoPath $repo).Count | Should Be 0
        } finally { Remove-TempRepo $repo }
    }

    It 'returns the phantom-dirty file paths' {
        $repo = New-TempRepo
        try {
            Set-PhantomScenario -RepoPath $repo
            $files = @(Get-PhantomFiles -RepoPath $repo)
            $files.Count | Should Be 1
            $files[0].Path | Should Be 'sample.txt'
            $files[0].Status | Should Be 'M'
        } finally { Remove-TempRepo $repo }
    }
}

Describe 'Invoke-Renormalize' {
    It 'stages the phantom diff so a follow-up commit clears it' {
        $repo = New-TempRepo
        try {
            Set-PhantomScenario -RepoPath $repo
            $staged = Invoke-Renormalize -RepoPath $repo
            ($staged -contains 'sample.txt') | Should Be $true
            Push-Location $repo
            try {
                git commit -q -m 'normalize' | Out-Null
            } finally { Pop-Location }
            Test-IsPhantomDirty -RepoPath $repo | Should Be $false
        } finally { Remove-TempRepo $repo }
    }
}

Describe 'Test-IsRealDirty' {
    It 'returns $false on a clean repo' {
        $repo = New-TempRepo
        try {
            Test-IsRealDirty -RepoPath $repo | Should Be $false
        } finally { Remove-TempRepo $repo }
    }

    It 'returns $false on a phantom-dirty repo' {
        $repo = New-TempRepo
        try {
            Set-PhantomScenario -RepoPath $repo
            Test-IsRealDirty -RepoPath $repo | Should Be $false
        } finally { Remove-TempRepo $repo }
    }

    It 'returns $true on a real-dirty repo' {
        $repo = New-TempRepo
        try {
            Set-RealDirtyScenario -RepoPath $repo
            Test-IsRealDirty -RepoPath $repo | Should Be $true
        } finally { Remove-TempRepo $repo }
    }
}

Describe 'Get-WorktreeHoldingBranch' {
    It 'returns the worktree currently holding the branch' {
        $repo = New-TempRepoWithRemote
        $wtRoot = Join-Path $repo '.claude/worktrees'
        $wtPath = Join-Path $wtRoot 'feature-here'
        try {
            New-Item -ItemType Directory -Path $wtRoot | Out-Null
            Push-Location $repo
            try {
                git worktree add -b feature/here $wtPath master 2>&1 | Out-Null
            } finally { Pop-Location }
            $holding = Get-WorktreeHoldingBranch -RepoPath $repo -Branch 'feature/here'
            $holding | Should Not Be $null
            $normExpected = ($wtPath -replace '\\','/')
            $normActual = ($holding.Path -replace '\\','/')
            $normActual | Should Be $normExpected
        } finally { Remove-TempRepo $repo }
    }

    It 'returns $null when no worktree holds the branch' {
        $repo = New-TempRepoWithRemote
        try {
            $holding = Get-WorktreeHoldingBranch -RepoPath $repo -Branch 'nonexistent'
            $holding | Should Be $null
        } finally { Remove-TempRepo $repo }
    }
}

Describe 'Get-StaleWorktrees' {
    It 'returns an empty array when no worktrees exist under the base' {
        $repo = New-TempRepoWithRemote
        try {
            $stale = @(Get-StaleWorktrees -RepoPath $repo -Base '.claude/worktrees' -ExcludePath $repo)
            $stale.Count | Should Be 0
        } finally { Remove-TempRepo $repo }
    }

    It 'lists a clean prunable worktree under the base with correct fields' {
        $repo = New-TempRepoWithRemote
        $wtRoot = Join-Path $repo '.claude/worktrees'
        $wtPath = Join-Path $wtRoot 'listme'
        try {
            New-Item -ItemType Directory -Path $wtRoot | Out-Null
            Push-Location $repo
            try {
                git worktree add -b feature/listme $wtPath master 2>&1 | Out-Null
            } finally { Pop-Location }
            Push-Location $wtPath
            try {
                git push -q origin feature/listme 2>&1 | Out-Null
            } finally { Pop-Location }
            $stale = @(Get-StaleWorktrees -RepoPath $repo -Base '.claude/worktrees' -ExcludePath $repo)
            $stale.Count | Should Be 1
            $stale[0].Branch | Should Be 'feature/listme'
            $stale[0].IsDirty | Should Be $false
            $stale[0].UnpushedCount | Should Be 0
            $stale[0].Prunable | Should Be $true
        } finally {
            Push-Location $repo
            try { & git -C $repo worktree remove --force $wtPath 2>&1 | Out-Null } catch {}
            Pop-Location
            Remove-TempRepo $repo
        }
    }
}

Describe 'Sync-MasterToOrigin' {
    It 'returns Renormalized + ExitCode 1 when phantom CRLF is detected' {
        $repo = New-TempRepoWithRemote
        try {
            Set-PhantomScenario -RepoPath $repo
            $out = Sync-MasterToOrigin -RepoPath $repo -WorktreeBase '.claude/worktrees' -Quiet
            $out.Status | Should Be 'Renormalized'
            $out.ExitCode | Should Be 1
            ($out.FilesNormalized -contains 'sample.txt') | Should Be $true
        } finally { Remove-TempRepo $repo }
    }

    It 'returns DirtyTree + ExitCode 1 when there are real (non-CRLF) changes' {
        $repo = New-TempRepoWithRemote
        try {
            Set-RealDirtyScenario -RepoPath $repo
            $out = Sync-MasterToOrigin -RepoPath $repo -WorktreeBase '.claude/worktrees' -Quiet
            $out.Status | Should Be 'DirtyTree'
            $out.ExitCode | Should Be 1
        } finally { Remove-TempRepo $repo }
    }

    It 'fast-forwards master to origin and returns Synced + ExitCode 0' {
        $repo = New-TempRepoWithRemote
        try {
            Push-Location $repo
            try {
                Write-FileWithEol -RepoPath $repo -RelPath 'README.md' -Content "hello`n" -LineEnding 'LF' | Out-Null
                git add README.md | Out-Null
                git commit -q -m 'remote commit' | Out-Null
                git push -q origin master | Out-Null
            } finally { Pop-Location }
            $out = Sync-MasterToOrigin -RepoPath $repo -WorktreeBase '.claude/worktrees' -Quiet
            $out.Status | Should Be 'Synced'
            $out.ExitCode | Should Be 0
        } finally { Remove-TempRepo $repo }
    }

    It 'is idempotent -- a second run after Synced is still Synced' {
        $repo = New-TempRepoWithRemote
        try {
            Push-Location $repo
            try {
                Write-FileWithEol -RepoPath $repo -RelPath 'README.md' -Content "hello`n" -LineEnding 'LF' | Out-Null
                git add README.md | Out-Null
                git commit -q -m 'remote commit' | Out-Null
                git push -q origin master | Out-Null
            } finally { Pop-Location }
            $first = Sync-MasterToOrigin -RepoPath $repo -WorktreeBase '.claude/worktrees' -Quiet
            $second = Sync-MasterToOrigin -RepoPath $repo -WorktreeBase '.claude/worktrees' -Quiet
            $first.Status | Should Be 'Synced'
            $second.Status | Should Be 'Synced'
            $first.ExitCode | Should Be 0
            $second.ExitCode | Should Be 0
        } finally { Remove-TempRepo $repo }
    }

    It 'returns DetachedHead + ExitCode 1 when HEAD is detached' {
        $repo = New-TempRepoWithRemote
        try {
            Push-Location $repo
            try {
                $prevPref = $ErrorActionPreference
                $ErrorActionPreference = 'Continue'
                try {
                    $null = & git checkout --detach HEAD 2>&1
                } catch { }
                $ErrorActionPreference = $prevPref
                $head = & git rev-parse --abbrev-ref HEAD 2>$null
                if ($head -ne 'HEAD') { throw "Test setup failed: HEAD did not detach (got '$head')" }
            } finally { Pop-Location }
            $out = Sync-MasterToOrigin -RepoPath $repo -WorktreeBase '.claude/worktrees' -Quiet
            $out.Status | Should Be 'DetachedHead'
            $out.ExitCode | Should Be 1
        } finally { Remove-TempRepo $repo }
    }
}
