#requires -Version 5.0
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'


function Get-GitRoot {
    param([string]$RepoPath = (Get-Location).Path)
    Push-Location $RepoPath -ErrorAction Stop
    try {
        $root = git rev-parse --show-toplevel 2>$null
        if ($LASTEXITCODE -ne 0 -or -not $root) { return $null }
        return $root.Trim()
    } finally { Pop-Location }
}

function Get-GitCommonDir {
    param([string]$RepoPath = (Get-Location).Path)
    Push-Location $RepoPath -ErrorAction Stop
    try {
        $commonDir = git rev-parse --git-common-dir 2>$null
        if ($LASTEXITCODE -ne 0 -or -not $commonDir) { return $null }
        if (-not [System.IO.Path]::IsPathRooted($commonDir)) {
            $commonDir = Join-Path $RepoPath $commonDir
        }
        return (Resolve-Path $commonDir).Path
    } finally { Pop-Location }
}

function Test-IsInsideWorktree {
    param([string]$RepoPath = (Get-Location).Path)
    $commonDir = Get-GitCommonDir -RepoPath $RepoPath
    $gitDir = $null
    Push-Location $RepoPath -ErrorAction Stop
    try {
        $gitDir = git rev-parse --git-dir 2>$null
        if ($LASTEXITCODE -ne 0 -or -not $gitDir) { return $false }
        if (-not [System.IO.Path]::IsPathRooted($gitDir)) {
            $gitDir = Join-Path $RepoPath $gitDir
        }
        $gitDir = (Resolve-Path $gitDir).Path
    } finally { Pop-Location }
    return ($gitDir -ne $commonDir)
}

function Get-CurrentBranch {
    param([string]$RepoPath = (Get-Location).Path)
    Push-Location $RepoPath -ErrorAction Stop
    try {
        $branch = git rev-parse --abbrev-ref HEAD 2>$null
        if ($LASTEXITCODE -ne 0) { return $null }
        return $branch.Trim()
    } finally { Pop-Location }
}



function Test-IsPhantomDirty {
    param([string]$RepoPath = (Get-Location).Path)
    Push-Location $RepoPath -ErrorAction Stop
    try {
        $status = git status --porcelain 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git status failed: $status" }
        if (-not $status) { return $false }
        $untracked = $status | Where-Object { $_ -match '^\?\? ' }
        if ($untracked) { return $false }
        $diffUnstaged = git diff --ignore-cr-at-eol 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git diff failed: $diffUnstaged" }
        if ($diffUnstaged) { return $false }
        $diffStaged = git diff --cached --ignore-cr-at-eol 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git diff --cached failed: $diffStaged" }
        if ($diffStaged) { return $false }
        return $true
    } finally { Pop-Location }
}

function Get-PhantomFiles {
    param([string]$RepoPath = (Get-Location).Path)
    Push-Location $RepoPath -ErrorAction Stop
    try {
        $status = git status --porcelain 2>$null
        if ($LASTEXITCODE -ne 0) { return @() }
        if (-not $status) { return @() }
        $result = @()
        foreach ($line in $status) {
            if ($line -match '^\?\? ') { continue }
            $code = $line.Substring(0, 2).Trim()
            $path = $line.Substring(3).Trim()
            $result += [PSCustomObject]@{ Path = $path; Status = $code }
        }
        return $result
    } finally { Pop-Location }
}

function Invoke-Renormalize {
    param([string]$RepoPath = (Get-Location).Path)
    Push-Location $RepoPath -ErrorAction Stop
    try {
        $null = git add --renormalize . 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git add --renormalize failed (exit $LASTEXITCODE)" }
        $files = git diff --cached --name-only 2>$null
        if ($LASTEXITCODE -ne 0) { return @() }
        return @($files | Where-Object { $_ })
    } finally { Pop-Location }
}

function Test-IsRealDirty {
    param([string]$RepoPath = (Get-Location).Path)
    Push-Location $RepoPath -ErrorAction Stop
    try {
        $status = git status --porcelain 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git status failed: $status" }
        if (-not $status) { return $false }
        $untracked = $status | Where-Object { $_ -match '^\?\? ' }
        if ($untracked) { return $true }
        $diffUnstaged = git diff --ignore-cr-at-eol 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git diff failed: $diffUnstaged" }
        if ($diffUnstaged) { return $true }
        $diffStaged = git diff --cached --ignore-cr-at-eol 2>$null
        if ($LASTEXITCODE -ne 0) { throw "git diff --cached failed: $diffStaged" }
        if ($diffStaged) { return $true }
        return $false
    } finally { Pop-Location }
}



function ConvertFrom-WorktreePorcelainBlock {
    param([string[]]$Lines)
    $info = [ordered]@{
        Path = $null
        HEAD = $null
        Branch = $null
        IsBare = $false
        IsDetached = $false
    }
    foreach ($line in $Lines) {
        if ($line -match '^worktree (.+)$') { $info.Path = $Matches[1].Trim() }
        elseif ($line -match '^HEAD ([0-9a-f]+)$') { $info.HEAD = $Matches[1].Trim() }
        elseif ($line -match '^branch ([^ ]+)$') { $info.Branch = $Matches[1].Trim() }
        elseif ($line -eq 'bare') { $info.IsBare = $true }
        elseif ($line -eq 'detached') { $info.IsDetached = $true }
    }
    return $info
}

function Get-AllWorktrees {
    param([string]$RepoPath = (Get-Location).Path)
    if (-not (Test-Path $RepoPath)) { return @() }
    $listOutput = & git -C $RepoPath worktree list --porcelain 2>$null
    if ($LASTEXITCODE -ne 0) { return @() }
    $blocks = @()
    $current = @()
    foreach ($line in $listOutput) {
        if ([string]::IsNullOrWhiteSpace($line)) {
            if ($current) { $blocks += ,$current; $current = @() }
        } else {
            $current += $line
        }
    }
    if ($current) { $blocks += ,$current }
    return @($blocks | ForEach-Object { ConvertFrom-WorktreePorcelainBlock -Lines $_ })
}

function Get-WorktreeHoldingBranch {
    param(
        [string]$RepoPath = (Get-Location).Path,
        [string]$Branch
    )
    $all = Get-AllWorktrees -RepoPath $RepoPath
    foreach ($w in $all) {
        if ($w.Branch -eq "refs/heads/$Branch") { return $w }
    }
    return $null
}

function Get-StaleWorktrees {
    param(
        [string]$RepoPath = (Get-Location).Path,
        [string]$Base = '.claude/worktrees',
        [string]$ExcludePath = (Get-Location).Path
    )
    $all = Get-AllWorktrees -RepoPath $RepoPath
    $baseFull = Join-Path $RepoPath $Base
    $baseFull = [System.IO.Path]::GetFullPath($baseFull)
    $result = @()
    foreach ($w in $all) {
        if ($w.IsBare) { continue }
        if (-not $w.Path) { continue }
        $pathFull = [System.IO.Path]::GetFullPath($w.Path)
        if (-not $pathFull.StartsWith($baseFull, [System.StringComparison]::OrdinalIgnoreCase)) { continue }
        if ($pathFull -ieq $ExcludePath) { continue }
        $ageDays = $null
        if ($w.HEAD) {
            Push-Location $RepoPath -ErrorAction SilentlyContinue
            try {
                $ts = & git -C $RepoPath log -1 --format='%ct' $w.HEAD 2>$null
                if ($LASTEXITCODE -eq 0 -and $ts) {
                    $epoch = [int]$ts
                    $ageDays = [int][math]::Floor(((Get-Date).ToUniversalTime() - (Get-Date -Date '1970-01-01').ToUniversalTime().AddSeconds($epoch)).TotalDays)
                }
            } finally { Pop-Location }
        }
        $isDirty = $false
        if (Test-Path $pathFull) {
            Push-Location $pathFull -ErrorAction SilentlyContinue
            try {
                $s = git status --porcelain 2>$null
                if ($LASTEXITCODE -eq 0 -and $s) { $isDirty = $true }
            } finally { Pop-Location }
        }
        $unpushed = 0
        if ($w.Branch -and (Test-Path $pathFull)) {
            $local = & git -C $pathFull rev-parse $w.Branch 2>$null
            if ($LASTEXITCODE -eq 0 -and $local) {
                $remoteRef = "origin/$($w.Branch -replace '^refs/heads/','')"
                $null = & git -C $pathFull rev-parse --verify --quiet $remoteRef 2>$null
                if ($LASTEXITCODE -eq 0) {
                    $count = & git -C $pathFull rev-list --count "$remoteRef..$($w.Branch)" 2>$null
                    if ($LASTEXITCODE -eq 0 -and $count) { $unpushed = [int]$count }
                } else {
                    $count = & git -C $pathFull rev-list --count $w.Branch 2>$null
                    if ($LASTEXITCODE -eq 0 -and $count) { $unpushed = [int]$count }
                }
            }
        }
        $shortSha = if ($w.HEAD) { $w.HEAD.Substring(0, [Math]::Min(7, $w.HEAD.Length)) } else { '' }
        $branchShort = if ($w.Branch) { $w.Branch -replace '^refs/heads/','' } else { '(detached)' }
        $result += [PSCustomObject]@{
            Path = $w.Path
            Branch = $branchShort
            Commit = $shortSha
            AgeDays = $ageDays
            IsDirty = $isDirty
            UnpushedCount = $unpushed
            Prunable = (-not $isDirty) -and ($unpushed -eq 0) -and (-not $w.IsBare)
        }
    }
    return $result
}

function Format-StaleWorktreeReport {
    param($Worktrees)
    if (-not $Worktrees -or $Worktrees.Count -eq 0) {
        return "Stale worktrees: none (clean)"
    }
    $sb = New-Object System.Text.StringBuilder
    [void]$sb.AppendLine("Stale worktrees under configured base:")
    $w = "{0,-50} {1,-30} {2,8} {3,-6} {4,8}" -f 'PATH','BRANCH','AGE(d)','DIRTY','UNPUSHED'
    [void]$sb.AppendLine("  $w")
    [void]$sb.AppendLine("  " + ('-' * 110))
    foreach ($t in ($Worktrees | Sort-Object AgeDays -Descending)) {
        $line = "{0,-50} {1,-30} {2,8} {3,-6} {4,8}" -f `
            $t.Path, $t.Branch, ($t.AgeDays -as [string]), $t.IsDirty, $t.UnpushedCount
        [void]$sb.AppendLine("  $line")
    }
    $prunable = @($Worktrees | Where-Object { $_.Prunable }).Count
    if ($prunable -gt 0) {
        [void]$sb.AppendLine("")
        [void]$sb.AppendLine("$prunable of these are prunable (clean, no unpushed). Re-run with -PruneWorktrees to remove.")
    }
    return $sb.ToString().TrimEnd()
}



function Sync-MasterToOrigin {
    [CmdletBinding()]
    param(
        [string]$RepoPath = (Get-Location).Path,
        [string]$Remote = 'origin',
        [string]$Branch = 'master',
        [string]$WorktreeBase = '.claude/worktrees',
        [switch]$PruneWorktrees,
        [switch]$DryRun,
        [switch]$Quiet
    )

    $result = [PSCustomObject]@{
        Status = ''
        Message = ''
        ExitCode = 0
        FilesNormalized = @()
        StaleWorktrees = @()
    }

    function Write-Log {
        param([string]$Msg)
        if (-not $Quiet) { Write-Host $Msg }
    }

    $root = Get-GitRoot -RepoPath $RepoPath
    if (-not $root) {
        $result.Status = 'NotARepo'
        $result.Message = "Not a git repository: $RepoPath"
        $result.ExitCode = 2
        return $result
    }
    $RepoPath = $root

    $isPhantom = Test-IsPhantomDirty -RepoPath $RepoPath
    if ($isPhantom) {
        $phantomFiles = Get-PhantomFiles -RepoPath $RepoPath
        $paths = @($phantomFiles | ForEach-Object { $_.Path })
        if ($DryRun) {
            Write-Log "[dry-run] Would renormalize: $($paths -join ', ')"
        } else {
            $normalized = Invoke-Renormalize -RepoPath $RepoPath
            $result.FilesNormalized = $normalized
            Write-Log "Renormalized (staged): $($normalized -join ', ')"
        }
        $result.Status = 'Renormalized'
        $result.Message = "Phantom CRLF diffs staged via `git add --renormalize .` (issue #112). Commit them and re-run to fast-forward master."
        $result.ExitCode = 1
        $result.StaleWorktrees = Get-StaleWorktrees -RepoPath $RepoPath -Base $WorktreeBase -ExcludePath $RepoPath
        if (-not $Quiet) { Write-Log (Format-StaleWorktreeReport $result.StaleWorktrees) }
        return $result
    }

    if (Test-IsRealDirty -RepoPath $RepoPath) {
        $result.Status = 'DirtyTree'
        $result.Message = "Working tree has uncommitted changes that are not phantom CRLF. Commit or stash them, then re-run. (No destructive action taken.)"
        $result.ExitCode = 1
        $result.StaleWorktrees = Get-StaleWorktrees -RepoPath $RepoPath -Base $WorktreeBase -ExcludePath $RepoPath
        if (-not $Quiet) { Write-Log (Format-StaleWorktreeReport $result.StaleWorktrees) }
        return $result
    }

    $currentBranch = Get-CurrentBranch -RepoPath $RepoPath
    $onTargetBranch = ($currentBranch -eq $Branch)

    if ($currentBranch -eq 'HEAD') {
        $result.Status = 'DetachedHead'
        $result.Message = "Repository is in detached HEAD state at $RepoPath. `git checkout $Branch` (or any named branch) first, then re-run."
        $result.ExitCode = 1
        $result.StaleWorktrees = Get-StaleWorktrees -RepoPath $RepoPath -Base $WorktreeBase -ExcludePath $RepoPath
        if (-not $Quiet) { Write-Log (Format-StaleWorktreeReport $result.StaleWorktrees) }
        return $result
    }

    if (-not $onTargetBranch) {
        $holding = Get-WorktreeHoldingBranch -RepoPath $RepoPath -Branch $Branch
        if ($holding) {
            $result.Status = 'WorktreeHoldsBranch'
            $result.Message = "Cannot checkout '$Branch' -- it is currently checked out at: $($holding.Path). Use that worktree, or remove it (`git worktree remove` requires -PruneWorktrees)."
            $result.ExitCode = 1
            $all = Get-StaleWorktrees -RepoPath $RepoPath -Base $WorktreeBase -ExcludePath $RepoPath
            $result.StaleWorktrees = $all
            if (-not $Quiet) { Write-Log (Format-StaleWorktreeReport $all) }
            return $result
        }
    }

    if (-not $onTargetBranch) {
        if ($DryRun) {
            Write-Log "[dry-run] Would git checkout $Branch"
        } else {
            Push-Location $RepoPath -ErrorAction Stop
            try {
                $co = git checkout $Branch 2>&1
                if ($LASTEXITCODE -ne 0) {
                    $result.Status = 'CheckoutFailed'
                    $result.Message = "git checkout $Branch failed: $co"
                    $result.ExitCode = 2
                    return $result
                }
            } finally { Pop-Location }
        }
    }

    if ($DryRun) {
        Write-Log "[dry-run] Would git fetch $Remote"
    } else {
        Push-Location $RepoPath -ErrorAction Stop
        try {
            $fetch = git fetch $Remote 2>&1
            if ($LASTEXITCODE -ne 0) {
                $result.Status = 'FetchFailed'
                $result.Message = "git fetch $Remote failed: $fetch"
                $result.ExitCode = 2
                return $result
            }
        } finally { Pop-Location }
    }

    if ($DryRun) {
        Write-Log "[dry-run] Would git merge --ff-only $Remote/$Branch"
    } else {
        Push-Location $RepoPath -ErrorAction Stop
        try {
            $merge = git merge --ff-only "$Remote/$Branch" 2>&1
            if ($LASTEXITCODE -ne 0) {
                $result.Status = 'MergeFailed'
                $result.Message = "git merge --ff-only $Remote/$Branch failed: $merge (likely local master has diverged; non-ff changes require a manual merge)."
                $result.ExitCode = 2
                return $result
            }
        } finally { Pop-Location }
    }

    $stale = Get-StaleWorktrees -RepoPath $RepoPath -Base $WorktreeBase -ExcludePath $RepoPath
    $result.StaleWorktrees = $stale
    if (-not $Quiet) { Write-Log (Format-StaleWorktreeReport $stale) }

    if ($PruneWorktrees -and $stale) {
        $prunable = @($stale | Where-Object { $_.Prunable })
        foreach ($t in $prunable) {
            if ($DryRun) {
                Write-Log "[dry-run] Would remove: $($t.Path)"
            } else {
                Push-Location (Get-GitCommonDir -RepoPath $RepoPath) -ErrorAction SilentlyContinue
                try {
                    $rm = git worktree remove --force $t.Path 2>&1
                    if ($LASTEXITCODE -ne 0) {
                        Write-Log "Could not remove $($t.Path): $rm"
                    } else {
                        Write-Log "Pruned: $($t.Path)"
                    }
                } finally { Pop-Location }
            }
        }
    }

    $result.Status = 'Synced'
    $result.Message = "On $Branch, up to date with $Remote/$Branch."
    $result.ExitCode = 0
    return $result
}


if ($MyInvocation.MyCommand.Path -ne $null -and $MyInvocation.InvocationName -ne '.') {
    $params = @{}
    if ($args.Count -gt 0) {
        for ($i = 0; $i -lt $args.Count; $i++) {
            $a = $args[$i]
            if ($a -like '-*') {
                $key = $a.TrimStart('-')
                $val = $true
                if ($i + 1 -lt $args.Count -and $args[$i+1] -notlike '-*') {
                    $val = $args[$i+1]
                    $i++
                }
                $params[$key] = $val
            }
        }
    }
    $result = Sync-MasterToOrigin @params
    if ($result.Message) { Write-Host $result.Message }
    exit $result.ExitCode
}
