param(
    [Parameter(Mandatory=$true)][string]$OutputDir,
    [Parameter(Mandatory=$true)][string]$RchDir,
    [Parameter(Mandatory=$true)][string]$FacadeDir,
    [string]$Compiler = "auto"
)

$ErrorActionPreference = 'Continue'

function Find-Compiler($name) {
    $cmd = Get-Command $name -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($p in @(
        "C:\ProgramData\mingw64\mingw64\bin\$name.exe",
        "C:\msys64\mingw64\bin\$name.exe",
        "C:\TDM-GCC-64\bin\$name.exe",
        "/usr/bin/$name",
        "/usr/local/bin/$name"
    )) {
        if (Test-Path $p) { return $p }
    }
    return $null
}

$useCompiler = $null
if ($Compiler -eq 'auto' -or $Compiler -eq 'gcc') {
    $useCompiler = Find-Compiler 'gcc'
}
if (-not $useCompiler -and ($Compiler -eq 'auto' -or $Compiler -eq 'clang')) {
    $useCompiler = Find-Compiler 'clang'
}

if (-not $useCompiler) {
    Write-Host "[BUILD-NATIVE-RA] No supported C compiler found (gcc, clang). Native RA build skipped." -ForegroundColor Yellow
    exit 2
}

Write-Host "[BUILD-NATIVE-RA] Compiler: $useCompiler"
Write-Host "[BUILD-NATIVE-RA] Output:   $OutputDir"

New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null
$objDir = Join-Path $OutputDir 'obj'
New-Item -ItemType Directory -Force -Path $objDir | Out-Null

$rchSources = @(
    'rapi\rc_api_common.c','rapi\rc_api_editor.c','rapi\rc_api_info.c','rapi\rc_api_runtime.c','rapi\rc_api_user.c',
    'rc_client.c','rc_client_external.c','rc_compat.c','rc_util.c','rc_version.c',
    'rcheevos\alloc.c','rcheevos\condition.c','rcheevos\condset.c','rcheevos\consoleinfo.c','rcheevos\format.c',
    'rcheevos\lboard.c','rcheevos\memref.c','rcheevos\operand.c','rcheevos\rc_validate.c','rcheevos\richpresence.c',
    'rcheevos\runtime.c','rcheevos\runtime_progress.c','rcheevos\trigger.c','rcheevos\value.c',
    'rhash\aes.c','rhash\cdreader.c','rhash\hash.c','rhash\hash_disc.c','rhash\hash_encrypted.c',
    'rhash\hash_rom.c','rhash\hash_zip.c','rhash\md5.c'
)

$srcDir   = Join-Path $RchDir 'src'
$incDir   = Join-Path $RchDir 'include'

$isWindows = ($env:OS -eq 'Windows_NT') -or $IsWindows
$isMac     = $IsMacOS
if ($isWindows) {
    $libName  = 'rcheevos_facade.dll'
    $linkExt  = @()
    $linkLibs = @('-lws2_32')
} elseif ($isMac) {
    $libName  = 'librcheevos_facade.dylib'
    $linkExt  = @('-fPIC', '-dynamiclib')
    $linkLibs = @()
} else {
    $libName  = 'librcheevos_facade.so'
    $linkExt  = @('-fPIC')
    $linkLibs = @('-lpthread', '-ldl')
}

$objFiles = @()
foreach ($src in $rchSources) {
    $objName = ($src -replace '\\','_') -replace '\.c$','.o'
    $objPath = Join-Path $objDir $objName
    $srcPath = Join-Path $srcDir $src
    $objFiles += $objPath

    if ((Test-Path $objPath) -and ((Get-Item $objPath).LastWriteTime -gt (Get-Item $srcPath).LastWriteTime)) {
        Write-Host "[BUILD-NATIVE-RA] cached: $src"
        continue
    }
    Write-Host "[BUILD-NATIVE-RA] cc: $src"
    & $useCompiler -c -std=c99 -O2 -fvisibility=hidden -DRC_CLIENT_SUPPORTS_HASH=1 `
        "-I$incDir" "-I$srcDir" "-I$srcDir\rcheevos" "-I$srcDir\rhash" "-I$srcDir\rapi" `
        $srcPath -o $objPath
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $objPath)) {
        Write-Host "[BUILD-NATIVE-RA] FAIL: $src (exit=$LASTEXITCODE)" -ForegroundColor Red
        exit 1
    }
}

$facObj = Join-Path $objDir 'ra_facade.o'
$objFiles += $facObj
$facSrc = Join-Path $FacadeDir 'ra_facade.c'
if (-not (Test-Path $facObj) -or ((Get-Item $facObj).LastWriteTime -lt (Get-Item $facSrc).LastWriteTime)) {
    Write-Host "[BUILD-NATIVE-RA] cc: ra_facade.c"
    & $useCompiler -c -std=c99 -O2 -fvisibility=default -DRA_FACADE_BUILDING=1 -DRC_CLIENT_SUPPORTS_HASH=1 `
        "-I$FacadeDir" "-I$incDir" "-I$srcDir" `
        $facSrc -o $facObj
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $facObj)) {
        Write-Host "[BUILD-NATIVE-RA] FAIL: ra_facade.c (exit=$LASTEXITCODE)" -ForegroundColor Red
        exit 1
    }
}

$libPath = Join-Path $OutputDir $libName
Write-Host "[BUILD-NATIVE-RA] link: $libPath"
$linkArgs = @('-shared') + $linkExt + @('-o', $libPath) + $objFiles + $linkLibs
& $useCompiler @linkArgs
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $libPath)) {
    Write-Host "[BUILD-NATIVE-RA] LINK FAILED (exit=$LASTEXITCODE)" -ForegroundColor Red
    exit 1
}

$libSize = (Get-Item $libPath).Length
Write-Host "[BUILD-NATIVE-RA] Built: $libPath ($libSize bytes)" -ForegroundColor Green

if ($isWindows) {
    $platformId = 'windows-x86_64'
    $resourceSubdir = 'windows'
} elseif ($isMac) {
    $platformId = 'macos-universal'
    $resourceSubdir = 'macos'
} else {
    $platformId = 'linux-x86_64'
    $resourceSubdir = 'linux'
}
$resourcePath = "native-ra/$resourceSubdir/$libName"
$sha256 = (Get-FileHash -Path $libPath -Algorithm SHA256).Hash
if ($null -eq $sha256 -or $sha256 -isnot [string] -or $sha256.Length -ne 64) {
    Write-Host "[BUILD-NATIVE-RA] WARNING: sha256 hash is not a 64-char string. Type=$($sha256.GetType().FullName) Value='$sha256'"
    $sha256 = [System.BitConverter]::ToString(
        [System.Security.Cryptography.SHA256]::Create().ComputeHash(
            [System.IO.File]::ReadAllBytes($libPath)
        )
    ).Replace('-', '')
}
$sha256 = $sha256.ToLower()
$libSize = (Get-Item -Path $libPath).Length
Write-Host "[BUILD-NATIVE-RA] libPath=$libPath"
Write-Host "[BUILD-NATIVE-RA] sha256 length=$($sha256.Length) preview=$($sha256.Substring(0, [Math]::Min(12, $sha256.Length)))"
$manifestPath = Join-Path $OutputDir 'MANIFEST.fragment.json'
$fragment = '{' + [Environment]::NewLine +
    '  "platforms": [' + [Environment]::NewLine +
    '    {' + [Environment]::NewLine +
    '      "platformId": "' + $platformId + '",' + [Environment]::NewLine +
    '      "libraryFilename": "' + $libName + '",' + [Environment]::NewLine +
    '      "resourcePath": "' + $resourcePath + '",' + [Environment]::NewLine +
    '      "sha256Hex": "' + $sha256 + '",' + [Environment]::NewLine +
    '      "sizeBytes": ' + $libSize + [Environment]::NewLine +
    '    }' + [Environment]::NewLine +
    '  ]' + [Environment]::NewLine +
    '}' + [Environment]::NewLine
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($manifestPath, $fragment, $utf8NoBom)
Write-Host "[BUILD-NATIVE-RA] Wrote manifest fragment: $manifestPath"

exit 0
