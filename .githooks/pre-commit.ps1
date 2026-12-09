$ErrorActionPreference = 'Stop'

$staged = @(git diff --cached --name-only -- '*.md' '*.yml' '*.yaml' `
        'src/main/kotlin/com/github/alondero/nestlin/gamepak/GamePak.kt' `
        'MAPPER_SUPPORT.md')
if ($staged.Count -eq 0) { exit 0 }

$python = if ($env:PYTHON) { $env:PYTHON } else { 'python' }
& $python 'tools/docs_lint.py'
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
