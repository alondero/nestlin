param(
    [Parameter(Mandatory = $true)][string]$TestClass,
    [string]$Method,
    [switch]$Mesen
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$task = if ($Mesen) { 'testMesenComparison' } else { 'test' }
$filter = if ($Method) { "$TestClass.$Method" } else { "*$TestClass*" }

Push-Location $repoRoot
try {
    $gradleOut = & cmd /c "gradlew.bat $task --tests `"$filter`" --rerun-tasks -q 2>&1"
    $gradleExit = $LASTEXITCODE

    $resultsDir = Join-Path $repoRoot "build\test-results\$task"
    $xmlFiles = @()
    if (Test-Path $resultsDir) {
        $xmlFiles = Get-ChildItem $resultsDir -Filter 'TEST-*.xml' |
            Where-Object { $_.BaseName -like "*$TestClass*" }
    }

    if ($xmlFiles.Count -eq 0) {
        Write-Output "No test results found for '$TestClass' under $resultsDir. Gradle output:"
        Write-Output (($gradleOut | Out-String) -replace "`0", '')
        exit ($(if ($gradleExit -ne 0) { $gradleExit } else { 1 }))
    }

    foreach ($file in $xmlFiles) {
        [xml]$xml = (Get-Content $file.FullName -Raw) -replace "`0", ''
        $suite = $xml.testsuite
        Write-Output ("=" * 70)
        Write-Output "$($suite.name): $($suite.tests) test(s), $($suite.failures) failure(s), $($suite.errors) error(s), $($suite.skipped) skipped"
        foreach ($case in $suite.testcase) {
            $status = 'PASS'
            $detail = $null
            foreach ($kind in @('failure', 'error')) {
                $node = $case.SelectSingleNode($kind)
                if ($node) { $status = $kind.ToUpper(); $detail = $node.InnerText }
            }
            if ($case.SelectSingleNode('skipped')) { $status = 'SKIPPED'; $detail = $case.SelectSingleNode('skipped').message }
            Write-Output "  [$status] $($case.name)"
            if ($detail) {
                ($detail -split "`n" | Select-Object -First 40) | ForEach-Object { Write-Output "    $_" }
            }
        }
        foreach ($stream in @('system-out', 'system-err')) {
            $node = $suite.SelectSingleNode($stream)
            if ($node -and $node.InnerText.Trim()) {
                Write-Output "--- $stream ---"
                Write-Output $node.InnerText.TrimEnd()
            }
        }
    }
    exit $gradleExit
}
finally {
    Pop-Location
}
