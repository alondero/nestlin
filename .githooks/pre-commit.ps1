$ErrorActionPreference = 'Stop'

$python = if ($env:PYTHON) { $env:PYTHON } else { 'python' }
& $python 'tools/repo_lint.py'
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& $python 'tools/docs_lint.py'
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
