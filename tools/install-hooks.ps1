$ErrorActionPreference = 'Stop'
git config core.hooksPath .githooks
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Output 'Installed repository hooks via core.hooksPath=.githooks'
